package com.mcserver.discordbot.game.unlock;

import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.mode.SideGuard;
import com.mcserver.discordbot.game.unlock.Unlocks.Stage;
import com.mcserver.discordbot.game.util.Confirm;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.SmithItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The {@code unlocks} module: better gear unlocks day by day, so nobody is far ahead of friends who can't play all day.
 * {@code /unlocks}. The days count for each game world by itself, from when the module first saw it. Locked gear can't
 * be crafted, worn or used, but is never taken away. Main thread only.
 */
public final class UnlocksModule implements Listener, CommandExecutor, TabCompleter {

    public static final String ID = "unlocks";
    private static final String RESTART = "cubora.unlocks.restart";
    private static final long QUIET_MS = 3000;

    private final Plugin plugin;
    private final SettingsService settings;
    private final AuditLog audit;
    private final Predicate<String> off;
    private final Predicate<Player> exempt;
    private final SideGuard guard;
    /** Kept with the overworld: when its days began, in seconds and in its own ticks. */
    private final NamespacedKey began;
    private final NamespacedKey beganTicks;
    private final Map<UUID, Long> told = new HashMap<>();
    /** The day it was at the last look, for each world. */
    private final Map<String, Long> known = new HashMap<>();
    private final Confirm confirm = new Confirm();
    private BukkitTask clock;

    /** @param off whether this feature is off in a world @param exempt who is in a match */
    public UnlocksModule(Plugin plugin, SettingsService settings, AuditLog audit, Predicate<String> off, Predicate<Player> exempt, Function<Player, Location> out) {
        this.plugin = plugin;
        this.settings = settings;
        this.audit = audit;
        this.off = off;
        this.exempt = exempt;
        this.began = new NamespacedKey(plugin, "unlocks_began");
        this.beganTicks = new NamespacedKey(plugin, "unlocks_began_ticks");
        this.guard = new SideGuard(plugin, (w, side) -> {
            Stage stage = side == World.Environment.NETHER ? Stage.NETHER : Stage.END;
            return off.test(w.getName()) || open(w, stage) ? null : why(w, stage);
        }, exempt, out);
    }

    public List<Listener> listeners() {
        return List.of(this, guard);
    }

    public void start() {
        clock = Bukkit.getScheduler().runTaskTimer(plugin, this::look, 20, 20);
    }

    public void stop() {
        if (clock != null) clock.cancel();
        clock = null;
        told.clear();
        known.clear();
        confirm.clear();
    }

    // ---- the days

    /** The overworld of the game world that a world belongs to. */
    private static World home(World w) {
        World over = Bukkit.getWorld(w.getName().replaceFirst("_(nether|the_end)$", ""));
        return over == null ? w : over;
    }

    private boolean minecraftDays() {
        return settings.getBoolean("unlocks.minecraft-days");
    }

    private long length() {
        return minecraftDays() ? Unlocks.DAY_TICKS : Unlocks.DAY_SECONDS;
    }

    private static long now() {
        return System.currentTimeMillis() / 1000;
    }

    private void begin(World home) {
        home.getPersistentDataContainer().set(began, PersistentDataType.LONG, now());
        home.getPersistentDataContainer().set(beganTicks, PersistentDataType.LONG, home.getFullTime());
    }

    private long passed(World w) {
        World home = home(w);
        PersistentDataContainer kept = home.getPersistentDataContainer();
        if (!kept.has(began, PersistentDataType.LONG)) begin(home);
        return minecraftDays() ? home.getFullTime() - kept.getOrDefault(beganTicks, PersistentDataType.LONG, 0L) : now() - kept.getOrDefault(began, PersistentDataType.LONG, 0L);
    }

    private long day(World w) {
        return Unlocks.day(passed(w), length());
    }

    private boolean open(World w, Stage stage) {
        long needed = settings.getInt(stage.key());
        return needed == 1 || Unlocks.open(needed, day(w));
    }

    private String when(World w, Stage stage) {
        long needed = settings.getInt(stage.key());
        if (needed == 0) return "locked on this server";
        long left = Unlocks.left(needed, passed(w), length());
        return "unlocks on day " + needed + ", in " + Durations.format(Math.max(60, minecraftDays() ? left / 20 : left));
    }

    private String why(World w, Stage stage) {
        return stage.label + ": " + when(w, stage) + ". Today is day " + day(w) + ". /unlocks shows everything.";
    }

    // ---- what is locked

    /** The stage that keeps a player from using this now, or null. */
    private Stage locked(Player p, ItemStack item) {
        Stage stage = item == null ? null : Unlocks.of(item.getType().name());
        if (stage == null || p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR || p.hasPermission("cubora.unlocks.bypass")) return null;
        return exempt.test(p) || off.test(p.getWorld().getName()) || open(p.getWorld(), stage) ? null : stage;
    }

    private boolean refuse(Player p, ItemStack item) {
        Stage stage = locked(p, item);
        if (stage == null) return false;
        long now = System.currentTimeMillis();
        Long last = told.get(p.getUniqueId());
        if (last == null || now - last >= QUIET_MS) {
            told.put(p.getUniqueId(), now);
            Msg.err(p, why(p.getWorld(), stage));
        }
        return true;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCraft(CraftItemEvent e) {
        if (e.getWhoClicked() instanceof Player p && refuse(p, e.getRecipe().getResult())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSmith(SmithItemEvent e) {
        if (e.getWhoClicked() instanceof Player p && refuse(p, e.getInventory().getResult())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (refuse(e.getPlayer(), e.getPlayer().getInventory().getItemInMainHand())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player p && refuse(p, p.getInventory().getItemInMainHand())) e.setCancelled(true);
    }

    /** Putting armour on with a click, tilling, stripping logs. Doors and chests still open. */
    @EventHandler(priority = EventPriority.LOW)
    public void onUse(PlayerInteractEvent e) {
        if (e.getAction().isRightClick() && e.useItemInHand() != Event.Result.DENY && locked(e.getPlayer(), e.getItem()) != null) {
            e.setUseItemInHand(Event.Result.DENY);
            if (e.getClickedBlock() == null || !e.getClickedBlock().getType().isInteractable()) refuse(e.getPlayer(), e.getItem());
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onGlide(EntityToggleGlideEvent e) {
        if (e.isGliding() && e.getEntity() instanceof Player p && refuse(p, p.getInventory().getChestplate())) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        told.remove(e.getPlayer().getUniqueId());
    }

    private void look() {
        guard.sweep();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.isDead()) continue;
            undress(p);
            announce(home(p.getWorld()));
        }
    }

    /** Armour that got on somehow goes back into the bags, or to the ground when they are full. */
    private void undress(Player p) {
        PlayerInventory bags = p.getInventory();
        ItemStack[] worn = bags.getArmorContents();
        for (int i = 0; i < worn.length; i++) {
            if (locked(p, worn[i]) == null) continue;
            ItemStack off = worn[i];
            refuse(p, off);
            worn[i] = null;
            bags.setArmorContents(worn);
            for (ItemStack rest : bags.addItem(off).values()) p.getWorld().dropItem(p.getLocation(), rest).setOwner(p.getUniqueId());
            worn = bags.getArmorContents();
        }
    }

    /** Tells everyone in a world once when a new day unlocks something. */
    private void announce(World home) {
        if (off.test(home.getName())) return;
        long day = day(home);
        Long before = known.put(home.getName(), day);
        if (before == null || before >= day) return;
        for (Stage s : Stage.values()) {
            long needed = settings.getInt(s.key());
            if (needed <= before || needed > day) continue;
            for (Player p : Bukkit.getOnlinePlayers()) if (home(p.getWorld()) == home) Msg.info(p, "Day " + day + ": unlocked now: " + s.label + ".");
        }
    }

    // ---- /unlocks

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        World w = sender instanceof Player p ? p.getWorld() : Bukkit.getWorlds().get(0);
        if (off.test(w.getName())) {
            Msg.info(sender, "Nothing is locked in this world.");
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("restart")) {
            if (!sender.hasPermission(RESTART)) Msg.err(sender, "You don't have permission.");
            else if (sender instanceof Player p && !confirm.check(p.getUniqueId(), "restart")) Msg.info(sender, "Today becomes day 1 in this world, and gear locks again. Type it again within 30 seconds to confirm.");
            else {
                begin(home(w));
                known.remove(home(w).getName());
                audit.record(sender.getName(), "unlocks.restart", home(w).getName(), "");
                Msg.ok(sender, "Today is day 1.");
            }
            return true;
        }
        Msg.info(sender, "Today is day " + day(w) + ".");
        for (Stage s : Stage.values()) Msg.raw(sender, (open(w, s) ? "§a✔ §f" + s.label : "§c✘ §f" + s.label + "§7: " + when(w, s)));
        if (sender.hasPermission(RESTART)) Msg.info(sender, "Change the days in /settings, Gear unlocks by day. /unlocks restart makes today day 1.");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 && sender.hasPermission(RESTART) ? Lookup.matching(List.of("restart"), args) : List.of();
    }
}
