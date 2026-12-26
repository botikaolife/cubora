package com.mcserver.discordbot.game.hunt;

import com.mcserver.discordbot.OldName;
import com.mcserver.discordbot.compat.ServerCompat;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.mode.KeptState;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.game.worlds.WorldsModule;
import com.mcserver.discordbot.settings.SettingsService;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.CompassMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * The {@code manhunt} module: the runners try to kill the dragon, the hunters have a compass that points at them.
 * {@code /manhunt}. It is played in a world of its own ({@code /worlds create manhunt}), which gets a new map for every
 * round. {@link Hunt} holds who is what. A round is not kept over a restart. Main thread only.
 */
public final class ManhuntModule implements Listener, CommandExecutor, TabCompleter {

    public static final String USE = "cubora.manhunt";
    public static final String MANAGE = "cubora.manhunt.manage";

    private static final int TICKS = 20;
    /** Seconds everyone has to arrive with their items of this world. */
    private static final int ARRIVE_SECONDS = 30;
    private static final int CALL_SECONDS = 30;
    private static final int POINT_SECONDS = 3;
    private static final int FULL_FOOD = 20;

    private enum Phase { ARRIVING, HEAD_START, HUNTING }

    private final Plugin plugin;
    private final SettingsService settings;
    private final WorldsModule worlds;
    private final AuditLog audit;
    private final Function<Player, String> busy;
    private final NamespacedKey compassKey;
    /** On players who were made spectators here, so that they can play again when the round is over. */
    private final NamespacedKey watchKey;

    private final Set<UUID> waiting = new LinkedHashSet<>();
    /** Chosen by staff in the menu; empty: drawn. */
    private final Set<UUID> chosen = new HashSet<>();
    /** Where each runner was last seen, by world. */
    private final Map<UUID, Map<String, Location>> seen = new HashMap<>();
    private Hunt hunt;
    private WorldsModule.Ground ground;
    private Phase phase;
    private int seconds;
    private int now;
    private int lastCall = -CALL_SECONDS;
    private boolean moving;
    private BukkitTask clock;

    /** @param busy why a player can't play right now, or null */
    public ManhuntModule(Plugin plugin, SettingsService settings, WorldsModule worlds, AuditLog audit, Function<Player, String> busy) {
        this.plugin = plugin;
        this.settings = settings;
        this.worlds = worlds;
        this.audit = audit;
        this.busy = busy;
        this.compassKey = new NamespacedKey(plugin, "hunt_compass");
        this.watchKey = new NamespacedKey(plugin, "hunt_watching");
    }

    public void start() {
        clock = Bukkit.getScheduler().runTaskTimer(plugin, this::second, TICKS, TICKS);
    }

    public void stop() {
        if (hunt != null) callOff("Manhunt was switched off.");
        if (clock != null) clock.cancel();
        clock = null;
        for (Player p : Bukkit.getOnlinePlayers()) play(p);
        waiting.clear();
        chosen.clear();
    }

    /** True for everyone in a running round, also between two worlds: nothing else may move them. */
    /** A round has begun and the world is played in. */
    public boolean running() {
        return hunt != null && phase != Phase.ARRIVING;
    }

    public boolean hunting(Player p) {
        return hunt != null && hunt.plays(p.getUniqueId());
    }

    private int number(String key) {
        return (int) settings.getInt("manhunt." + key);
    }

    private static Player online(UUID u) {
        return Bukkit.getPlayer(u);
    }

    private boolean there(Player p) {
        return p != null && ground != null && ground.worlds().contains(p.getWorld().getName());
    }

    // ---- before the round

    private void join(Player p) {
        String no = busy.apply(p);
        if (worlds.manhunt() == null) {
            Msg.err(p, "There is no Manhunt world yet." + (p.hasPermission(WorldsModule.ADMIN) ? " /worlds create manhunt makes one." : " Ask staff to make one."));
        } else if (no != null) {
            Msg.err(p, no);
        } else if (hunt != null) {
            joinLate(p);
        } else if (!waiting.add(p.getUniqueId())) {
            Msg.info(p, "You are on the list already. " + players().size() + " want to play.");
        } else {
            Msg.ok(p, "You are on the list for Manhunt.");
            if (!settings.getBoolean("manhunt.announce") || now - lastCall < CALL_SECONDS) return;
            lastCall = now;
            for (Player other : Bukkit.getOnlinePlayers()) if (other != p && other.hasPermission(USE)) Msg.info(other, "§f" + p.getName() + "§7 wants to play Manhunt. Join with §f/manhunt join");
        }
    }

    private void joinLate(Player p) {
        if (phase == Phase.ARRIVING) {
            Msg.err(p, "The round is starting. Try again in a moment.");
            return;
        }
        if (!hunt.joinLate(p.getUniqueId())) {
            Msg.err(p, hunt.isOut(p.getUniqueId()) ? "You were caught. You can play again in the next round." : "You are in this round already.");
            return;
        }
        waiting.add(p.getUniqueId());
        tell("§f" + p.getName() + "§7 joins the hunters.");
        if (!there(p)) send(p); // their mode is set once they are there, see second()
    }

    private void leave(Player p) {
        boolean was = waiting.remove(p.getUniqueId());
        chosen.remove(p.getUniqueId());
        if (hunting(p)) {
            if (hunt.caught(p.getUniqueId())) tell("§f" + p.getName() + "§7 gave up.");
            hunt.remove(p.getUniqueId());
            p.removePotionEffect(PotionEffectType.BLINDNESS);
            takeCompass(p);
            Msg.ok(p, "You left the round. /worlds takes you somewhere else.");
            if (phase != Phase.ARRIVING) decide();
        } else if (was) Msg.ok(p, "You are off the list.");
        else Msg.info(p, "You are not on the list.");
    }

    /** Who would play now. */
    private List<Player> players() {
        List<Player> out = new ArrayList<>();
        for (UUID u : waiting) {
            Player p = online(u);
            if (p != null) out.add(p);
        }
        return out;
    }

    /** @param words names of the runners, or {@code random} with how many; empty for what was clicked in the menu */
    private void begin(CommandSender by, List<String> words) {
        if (hunt != null) {
            Msg.err(by, "A round is running already. /manhunt stop ends it.");
            return;
        }
        ground = worlds.manhunt();
        if (ground == null) {
            Msg.err(by, "There is no Manhunt world yet. /worlds create manhunt makes one.");
            return;
        }
        for (Player p : players()) {
            String no = busy.apply(p);
            if (no == null) continue;
            waiting.remove(p.getUniqueId());
            Msg.err(p, no);
        }
        Set<UUID> runners = new LinkedHashSet<>();
        int draw = 1;
        if (!words.isEmpty() && words.get(0).equalsIgnoreCase("random")) {
            if (words.size() > 1) {
                if (!words.get(1).matches("[1-9][0-9]?")) {
                    Msg.err(by, "Usage: /manhunt start random [how many runners]");
                    return;
                }
                draw = Integer.parseInt(words.get(1));
            }
        } else if (!words.isEmpty()) {
            for (String name : words) {
                Player p = Bukkit.getPlayerExact(name);
                if (p == null || !waiting.contains(p.getUniqueId())) {
                    Msg.err(by, name + " is not on the list. They join with /manhunt join.");
                    return;
                }
                runners.add(p.getUniqueId());
            }
        } else {
            for (Player p : players()) if (chosen.contains(p.getUniqueId())) runners.add(p.getUniqueId());
        }
        List<UUID> all = players().stream().map(Player::getUniqueId).toList();
        if (all.size() < 2) {
            Msg.err(by, "Manhunt needs at least two players. They join with /manhunt join.");
            return;
        }
        if (runners.isEmpty()) runners = Hunt.draw(all, draw, new Random());
        Hunt next = new Hunt(runners, all);
        if (!next.possible()) {
            Msg.err(by, "Somebody has to hunt. Choose fewer runners.");
            return;
        }
        if (worlds.mapUsed()) {
            for (Player p : players()) Msg.info(p, "A new map is being made. The server pauses for 5 to 20 seconds.");
            List<File> old = worlds.newManhuntMap(by.getName());
            if (old == null) {
                Msg.err(by, "The new map could not be made (see the server log).");
                return;
            }
            if (!settings.getBoolean("manhunt.keep-maps")) delete(old);
            ground = worlds.manhunt();
        }
        worlds.mapUsed(true);
        audit.record(by.getName(), "manhunt.start", ground.id(), all.size() + " players");
        hunt = next;
        phase = Phase.ARRIVING;
        seconds = 0;
        seen.clear();
        World w = Bukkit.getWorld(ground.worlds().get(0));
        // The ground where they arrive first, without making the server wait for it.
        w.getChunkAtAsync(w.getSpawnLocation()).thenRun(() -> Tasks.sync(plugin, () -> {
            if (hunt != next) return;
            seconds = 0;
            for (UUID u : next.all()) if (online(u) != null) send(online(u));
        }));
    }

    /** The map of the round before. It was made for that round only, and nothing in it can be taken elsewhere. */
    private void delete(List<File> folders) {
        for (File f : folders) if (!f.getName().startsWith("cubora_")) return; // not where this plugin makes worlds
        Bukkit.getScheduler().runTaskLaterAsynchronously(plugin, () -> {
            for (File f : folders) {
                try (Stream<Path> all = Files.walk(f.toPath())) {
                    for (Path one : all.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(one);
                } catch (IOException e) {
                    plugin.getLogger().warning("The old Manhunt map " + f.getName() + " could not be deleted: " + e.getMessage());
                }
            }
        }, 5 * TICKS);
    }

    private void send(Player p) {
        Location to = worlds.spawnOf(ground.id());
        if (to == null) return;
        moving = true;
        try {
            p.leaveVehicle();
            p.teleport(to);
        } finally {
            moving = false;
        }
    }

    // ---- the round

    private void second() {
        now++;
        for (Player p : Bukkit.getOnlinePlayers()) if (hunt == null || !there(p)) play(p);
        if (hunt == null) return;
        WorldsModule.Ground still = worlds.manhunt();
        if (still == null || !still.worlds().equals(ground.worlds())) {
            callOff("The Manhunt world was closed.");
            return;
        }
        seconds++;
        switch (phase) {
            case ARRIVING -> arriving();
            case HEAD_START -> headStart();
            case HUNTING -> { }
        }
        if (hunt == null || phase == Phase.ARRIVING) return;
        for (UUID u : hunt.running()) {
            Player p = online(u);
            if (there(p)) seen.computeIfAbsent(u, k -> new HashMap<>()).put(p.getWorld().getName(), p.getLocation());
            if (hunt.goneTooLong(u, there(p), now, number("rejoin-minutes") * 60L) && hunt.caught(u)) {
                tell("§f" + Bukkit.getOfflinePlayer(u).getName() + "§7 was away for too long and is out.");
            }
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!there(p) || p.isDead() || !worlds.settled(p)) continue;
            if (hunt.hunts(p.getUniqueId())) {
                play(p);
                if (settings.getBoolean("manhunt.compass")) point(p);
            } else if (!hunt.runs(p.getUniqueId())) watch(p);
        }
        decide();
    }

    /** Waits until everybody has the items of this world, because those are taken away now. */
    private void arriving() {
        List<Player> ready = new ArrayList<>();
        for (UUID u : hunt.all()) {
            Player p = online(u);
            if (there(p) && !p.isDead() && worlds.settled(p)) ready.add(p);
        }
        if (ready.size() < hunt.all().size() && seconds < ARRIVE_SECONDS) return;
        for (UUID u : hunt.all()) {
            Player p = online(u);
            if (ready.contains(p)) continue;
            hunt.remove(u);
            if (p != null) Msg.err(p, "You did not arrive in time, so this round starts without you.");
        }
        if (!hunt.possible()) {
            callOff("Not enough players arrived.");
            return;
        }
        World w = ready.get(0).getWorld();
        w.setTime(0);
        w.setStorm(false);
        int head = number("head-start");
        String runners = String.join(", ", hunt.running().stream().map(u -> online(u).getName()).toList());
        for (Player p : ready) {
            fresh(p);
            boolean runs = hunt.runs(p.getUniqueId());
            title(p, runs ? "§aRun!" : "§cHunt!", runs ? "§7Kill the dragon and stay alive" : "§7Stop §f" + runners);
            if (!runs && head > 0) p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, (head + 2) * TICKS, 0, false, false));
        }
        tell("The hunt begins! Running: §f" + runners + "§7. They win when the dragon dies, the hunters when every runner is dead.");
        phase = head > 0 ? Phase.HEAD_START : Phase.HUNTING;
        seconds = 0;
    }

    /** Everyone starts with nothing. Only called for players who carry the items of this world. */
    private void fresh(Player p) {
        p.closeInventory();
        KeptState.clear(p);
        p.getEnderChest().clear();
        p.setGameMode(GameMode.SURVIVAL);
        p.getPersistentDataContainer().remove(watchKey);
        AttributeInstance most = p.getAttribute(ServerCompat.maxHealth());
        p.setHealth(most == null ? 20 : most.getValue());
        p.setFoodLevel(FULL_FOOD);
        p.setSaturation(5);
        p.setFireTicks(0);
        ServerCompat.bed(p, null);
    }

    private void headStart() {
        int left = number("head-start") - seconds;
        for (UUID u : hunt.all()) {
            Player p = online(u);
            if (p != null && left > 0) hint(p, hunt.hunts(u) ? "§cYou may hunt in " + left + "..." : "§aThe hunters start in " + left + "...");
        }
        if (left > 0) return;
        phase = Phase.HUNTING;
        for (UUID u : hunt.hunters()) {
            Player p = online(u);
            if (p != null) p.removePotionEffect(PotionEffectType.BLINDNESS);
        }
        tell("§cThe hunters are free!");
    }

    private void decide() {
        if (hunt == null) return;
        if (hunt.huntersWon()) over("§cThe hunters win!", "Every runner was caught.");
        else if (hunt.hunters().isEmpty()) over("§aThe runners win!", "No hunter is left.");
        else if (phase == Phase.HUNTING && number("minutes") > 0 && seconds >= number("minutes") * 60) over("§aThe runners win!", "They stayed alive until the time was up.");
    }

    private void over(String title, String why) {
        for (Player p : listeners()) {
            title(p, title, "§7" + why);
            Msg.info(p, title + "§7 " + why + " Everyone stays on the list: /manhunt start begins the next round on a new map.");
        }
        clean();
    }

    private void callOff(String why) {
        for (Player p : listeners()) Msg.err(p, "The round was called off. " + why);
        clean();
    }

    private void clean() {
        for (UUID u : hunt.all()) {
            Player p = online(u);
            if (p == null) continue;
            takeCompass(p);
            if (phase == Phase.HEAD_START) p.removePotionEffect(PotionEffectType.BLINDNESS);
        }
        hunt = null;
        phase = null;
        ground = null;
        seen.clear();
        chosen.clear();
    }

    /** Everyone in the round, and who watches. */
    private Set<Player> listeners() {
        Set<Player> out = new LinkedHashSet<>();
        for (Player p : Bukkit.getOnlinePlayers()) if (hunting(p) || there(p)) out.add(p);
        return out;
    }

    private void tell(String text) {
        for (Player p : listeners()) Msg.info(p, text);
    }

    private static net.kyori.adventure.text.Component text(Player p, String line) {
        return LegacyComponentSerializer.legacySection().deserialize(Msg.tr(p, line));
    }

    private static void title(Player p, String big, String small) {
        p.showTitle(Title.title(text(p, big), text(p, small)));
    }

    private static void hint(Player p, String line) {
        p.sendActionBar(text(p, line));
    }

    // ---- watching

    private void watch(Player p) {
        if (p.getGameMode() != GameMode.SURVIVAL && p.getGameMode() != GameMode.ADVENTURE) return;
        p.getPersistentDataContainer().set(watchKey, PersistentDataType.BYTE, (byte) 1);
        p.setGameMode(GameMode.SPECTATOR);
        Msg.info(p, hunt.isOut(p.getUniqueId()) ? "You were caught. You can watch the rest of the round." : "A Manhunt is running, so you are watching. /manhunt join makes you a hunter.");
    }

    /** Someone who only watched plays again. The mark stays while they are in another world, where it means nothing. */
    private void play(Player p) {
        if (!p.getPersistentDataContainer().has(watchKey, PersistentDataType.BYTE)) return;
        WorldsModule.Ground here = worlds.manhunt();
        if (here == null || !here.id().equals(worlds.at(p)) || p.isDead() || !worlds.settled(p)) return;
        p.getPersistentDataContainer().remove(watchKey);
        if (p.getGameMode() != GameMode.SPECTATOR) return;
        Location to = worlds.spawnOf(here.id());
        moving = true;
        try {
            if (to != null) p.teleport(to); // they may hang inside a mountain
        } finally {
            moving = false;
        }
        p.setGameMode(GameMode.SURVIVAL);
        p.setFallDistance(0);
    }

    // ---- the compass

    private boolean isCompass(ItemStack item) {
        return item != null && item.getType() == Material.COMPASS && item.hasItemMeta() && OldName.has(item.getItemMeta().getPersistentDataContainer(), compassKey, PersistentDataType.BYTE);
    }

    private ItemStack compass(Player p) {
        for (ItemStack i : p.getInventory().getContents()) if (isCompass(i)) return i;
        if (isCompass(p.getItemOnCursor())) return p.getItemOnCursor();
        ItemStack made = Items.make(Material.COMPASS, "§aRunner compass", "§7Points at the nearest runner");
        CompassMeta meta = (CompassMeta) made.getItemMeta();
        meta.getPersistentDataContainer().set(compassKey, PersistentDataType.BYTE, (byte) 1);
        made.setItemMeta(meta);
        if (!p.getInventory().addItem(made).isEmpty()) return null; // no room: again in a second
        return null;
    }

    private void takeCompass(Player p) {
        if (!there(p) || !worlds.settled(p)) return;
        ItemStack[] all = p.getInventory().getContents();
        for (int i = 0; i < all.length; i++) if (isCompass(all[i])) p.getInventory().setItem(i, null);
        if (isCompass(p.getItemOnCursor())) p.setItemOnCursor(null);
    }

    private void point(Player hunter) {
        ItemStack item = compass(hunter);
        if (item == null) return;
        String world = hunter.getWorld().getName();
        UUID nearest = null;
        boolean here = false;
        double best = Double.MAX_VALUE;
        for (UUID u : hunt.running()) {
            Location at = seen.getOrDefault(u, Map.of()).get(world);
            if (at == null) continue;
            Player p = online(u);
            boolean is = there(p) && p.getWorld().equals(hunter.getWorld());
            double far = at.distanceSquared(hunter.getLocation());
            if (nearest == null || is && !here || is == here && far < best) { // where one is beats where one was
                nearest = u;
                here = is;
                best = far;
            }
        }
        Location to = nearest == null ? null : seen.get(nearest).get(world);
        boolean plain = hunter.getWorld().getEnvironment() == World.Environment.NORMAL;
        // In the overworld every compass follows the player's target. In the other two only a lodestone does, and a changed
        // item makes the hand twitch, so that is done less often.
        if (to != null && plain) hunter.setCompassTarget(to);
        if (plain || to != null && now % POINT_SECONDS == 0) lodestone(item, plain ? null : to);
        if (!isCompass(hunter.getInventory().getItemInMainHand()) && !isCompass(hunter.getInventory().getItemInOffHand())) return;
        if (nearest == null) hint(hunter, "§7No runner was here yet.");
        else {
            String name = Bukkit.getOfflinePlayer(nearest).getName();
            hint(hunter, here ? "§aPoints at " + name : "§e" + name + " left this dimension here");
        }
    }

    private static void lodestone(ItemStack item, Location to) {
        CompassMeta meta = (CompassMeta) item.getItemMeta();
        Location old = meta.hasLodestone() ? meta.getLodestone() : null;
        if (to == null ? old == null : old != null && old.getWorld() == to.getWorld() && old.getBlockX() == to.getBlockX() && old.getBlockZ() == to.getBlockZ()) return;
        meta.setLodestoneTracked(false);
        meta.setLodestone(to);
        item.setItemMeta(meta);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (isCompass(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }

    // ---- what happens

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        e.getDrops().removeIf(this::isCompass);
        if (phase == null || phase == Phase.ARRIVING || !there(p) || !hunt.caught(p.getUniqueId())) return;
        int left = hunt.running().size();
        if (left > 0) tell("§f" + p.getName() + "§7 was caught. Still running: " + left + ".");
        else Bukkit.getScheduler().runTask(plugin, this::decide);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDragon(EntityDeathEvent e) {
        if (!(e.getEntity() instanceof EnderDragon) || phase == null || phase == Phase.ARRIVING || !ground.worlds().contains(e.getEntity().getWorld().getName())) return;
        over("§aThe runners win!", "The dragon is dead.");
    }

    /** Nobody warps away from a hunt. Portals, pearls and staff's own /tp still work. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        if (moving || e.getCause() != PlayerTeleportEvent.TeleportCause.PLUGIN || !hunting(e.getPlayer()) || !there(e.getPlayer())) return;
        e.setCancelled(true);
        Msg.err(e.getPlayer(), "Not during a Manhunt. /manhunt leave takes you out.");
    }

    // ---- hunters stand still at first

    private boolean frozen(Player p) {
        return phase != null && phase != Phase.HUNTING && there(p) && (phase == Phase.ARRIVING ? hunt.plays(p.getUniqueId()) : hunt.hunts(p.getUniqueId()));
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (e instanceof PlayerTeleportEvent || !frozen(e.getPlayer())) return;
        Location from = e.getFrom();
        Location to = e.getTo();
        if (from.getX() == to.getX() && from.getZ() == to.getZ()) return;
        to.setX(from.getX());
        to.setZ(from.getZ());
        e.setTo(to);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (frozen(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onUse(PlayerInteractEvent e) {
        if (frozen(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHurt(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && frozen(p)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        Object by = e.getDamager() instanceof Projectile shot ? shot.getShooter() : e.getDamager();
        if (by instanceof Player p && frozen(p)) e.setCancelled(true);
    }

    // ---- /manhunt

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("start") || sub.equals("stop")) {
            if (!sender.hasPermission(MANAGE)) Msg.err(sender, "You don't have permission.");
            else if (sub.equals("start")) begin(sender, List.of(args).subList(1, args.length));
            else if (hunt == null) Msg.err(sender, "No round is running.");
            else {
                audit.record(sender.getName(), "manhunt.stop", ground.id(), "");
                callOff("Staff stopped it.");
            }
            return true;
        }
        if (sender instanceof Player p && sub.isEmpty() && hunt == null) menu(p);
        else if (sender instanceof Player p && sub.equals("join")) join(p);
        else if (sender instanceof Player p && sub.equals("leave")) leave(p);
        else {
            if (hunt == null) Msg.info(sender, "No round is running. On the list: " + names(players()));
            else {
                Msg.info(sender, "Running: §f" + String.join(", ", hunt.running().stream().map(u -> Bukkit.getOfflinePlayer(u).getName()).toList()));
                Msg.info(sender, "Hunting: §f" + String.join(", ", hunt.hunters().stream().map(u -> Bukkit.getOfflinePlayer(u).getName()).toList()));
            }
            Msg.info(sender, "/manhunt join | leave" + (sender.hasPermission(MANAGE) ? " | start [runner names, or random and how many] | stop" : ""));
        }
        return true;
    }

    private static String names(List<Player> list) {
        return list.isEmpty() ? "nobody" : String.join(", ", list.stream().map(Player::getName).toList());
    }

    private void menu(Player viewer) {
        MenuManager.open(viewer, MenuManager.paged("Manhunt", () -> {
            List<MenuManager.Entry> out = new ArrayList<>();
            boolean manage = viewer.hasPermission(MANAGE);
            for (Player p : players()) {
                boolean runs = chosen.contains(p.getUniqueId());
                List<String> lore = new ArrayList<>(List.of(runs ? "§aRuns" : chosen.isEmpty() ? "§7Runners are drawn" : "§cHunts"));
                if (manage) lore.add("§eClick to change");
                out.add(new MenuManager.Entry(Items.make(runs ? Material.DIAMOND_BOOTS : Material.IRON_SWORD, 1, "§f" + p.getName(), lore), !manage ? null : click -> {
                    if (!viewer.hasPermission(MANAGE)) return;
                    if (!chosen.remove(p.getUniqueId())) chosen.add(p.getUniqueId());
                    MenuManager.refresh(viewer);
                }));
            }
            return out;
        }, menu -> {
            boolean on = waiting.contains(viewer.getUniqueId());
            menu.set(menu.bottomRow() + 2, Items.make(on ? Material.RED_BED : Material.LIME_BED, on ? "§cLeave the list" : "§aI want to play"), click -> {
                if (on) leave(viewer);
                else join(viewer);
                MenuManager.refresh(viewer);
            });
            if (viewer.hasPermission(MANAGE)) {
                menu.set(menu.bottomRow() + 6, Items.make(Material.COMPASS, "§aStart the hunt", "§7Click names above to choose who runs.", "§7Otherwise one runner is drawn."), click -> {
                    MenuManager.close(viewer);
                    if (viewer.hasPermission(MANAGE)) begin(viewer, List.of());
                });
            }
        }));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        boolean manage = sender.hasPermission(MANAGE);
        if (args.length == 1) return Lookup.matching(manage ? List.of("join", "leave", "status", "start", "stop") : List.of("join", "leave", "status"), args);
        if (!manage || !args[0].equalsIgnoreCase("start")) return List.of();
        List<String> out = new ArrayList<>(players().stream().map(Player::getName).toList());
        if (args.length == 2) out.add("random");
        return Lookup.matching(out, args);
    }
}
