package com.mcserver.discordbot.game.troll;

import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Chicken;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import net.kyori.adventure.text.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Function;

/**
 * The {@code troll} module: harmless pranks for staff, {@code /troll <player> <prank>}. Sounds and messages reach only
 * the one who is pranked. Nothing is damaged, given or taken for good, and whatever moves a player leaves them on safe ground.
 * Main thread only.
 */
public final class TrollModule implements Listener, CommandExecutor, TabCompleter {

    public static final String USE = "cubora.troll";
    /** Who has this can't be pranked. Nobody has it unless it is given. */
    public static final String EXEMPT = "cubora.troll.exempt";

    private static final String TAG = "cubora_troll";
    private static final int TICKS = 20;
    private static final int CHICKENS = 16;
    private static final int CHICKEN_SECONDS = 10;
    private static final int SPIN_TICKS = 50;
    private static final Map<String, String> SOUNDS = Map.ofEntries(
            Map.entry("creeper", "entity.creeper.primed"),
            Map.entry("tnt", "entity.tnt.primed"),
            Map.entry("ghast", "entity.ghast.scream"),
            Map.entry("enderman", "entity.enderman.stare"),
            Map.entry("cave", "ambient.cave"),
            Map.entry("door", "entity.zombie.attack_wooden_door"),
            Map.entry("pig", "entity.pig.ambient"),
            Map.entry("goat", "entity.goat.screaming.ambient"),
            Map.entry("burp", "entity.player.burp"),
            Map.entry("no", "entity.villager.no"),
            Map.entry("warden", "entity.warden.nearby_closest"));
    private static final List<String> SOUND_NAMES = SOUNDS.keySet().stream().sorted().toList();

    private final Plugin plugin;
    private final SettingsService settings;
    private final AuditLog audit;
    private final Function<Player, String> busy;
    private boolean on;
    private final Random random = new Random();
    /** What runs on a pranked player right now. */
    private final Map<UUID, BukkitTask> running = new HashMap<>();
    private final Map<UUID, Long> last = new HashMap<>();
    private final List<Entity> chickens = new ArrayList<>();

    /** @param busy why a player must be left alone right now, or null */
    public TrollModule(Plugin plugin, SettingsService settings, AuditLog audit, Function<Player, String> busy) {
        this.plugin = plugin;
        this.settings = settings;
        this.audit = audit;
        this.busy = busy;
    }

    public void start() {
        on = true;
    }

    public void stop() {
        on = false;
        stopAll();
    }

    private void stopAll() {
        for (Player p : Bukkit.getOnlinePlayers()) HiddenItems.giveBack(p);
        running.values().forEach(BukkitTask::cancel);
        running.clear();
        last.clear();
        chickens.forEach(Entity::remove);
        chickens.clear();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(USE)) {
            Msg.err(sender, "You don't have permission.");
            return true;
        }
        if (args.length == 0) {
            if (sender instanceof Player player) choosePlayer(player);
            else usage(sender);
            return true;
        }
        if (args[0].equalsIgnoreCase("stop") && args.length == 1) {
            stopAll();
            Msg.ok(sender, "All pranks stopped.");
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target != null && sender instanceof Player player && !player.canSee(target)) target = null;
        if (target == null) {
            Msg.err(sender, "No player called '" + args[0] + "' is online.");
        } else if (args.length == 1) {
            if (sender instanceof Player player) choosePrank(player, target);
            else usage(sender);
        } else if (args[1].equalsIgnoreCase("stop")) {
            cancel(target.getUniqueId());
            Msg.ok(sender, "Stopped.");
        } else {
            Prank prank = Prank.find(args[1]);
            if (prank == null) usage(sender);
            else play(sender, target, prank, args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : null);
        }
        return true;
    }

    private void usage(CommandSender sender) {
        Msg.info(sender, "Usage: /troll <player> <sound|song|lag|boom|ban|spin|chickens|vanish|stop>");
    }

    private void play(CommandSender sender, Player target, Prank prank, String which) {
        // Asked here, when it happens: a menu may have been open while a permission or a switch changed.
        if (!sender.hasPermission(USE) || !on) {
            Msg.err(sender, "You can't do that now.");
            return;
        }
        if (!settings.getBoolean(prank.key())) {
            Msg.err(sender, "That prank is switched off (" + prank.key() + ").");
            return;
        }
        if (!target.isOnline() || target.isDead()) {
            Msg.err(sender, "Not right now.");
            return;
        }
        if (target != sender && target.hasPermission(EXEMPT) || busy.apply(target) != null) {
            Msg.err(sender, target.getName() + " has to be left alone right now.");
            return;
        }
        if (prank == Prank.SOUND && which != null && !SOUNDS.containsKey(which)) {
            Msg.err(sender, "Sounds: " + String.join(", ", SOUND_NAMES));
            return;
        }
        Tune tune = which == null ? Tune.values()[random.nextInt(Tune.values().length)] : Tune.find(which);
        if (prank == Prank.SONG && tune == null) {
            Msg.err(sender, "Songs: ode, twinkle, birthday");
            return;
        }
        UUID uuid = target.getUniqueId();
        long now = System.currentTimeMillis();
        long wait = settings.getInt("troll.cooldown-seconds") * 1000 - (now - last.getOrDefault(uuid, 0L));
        if (wait > 0) {
            Msg.err(sender, "Give " + target.getName() + " a moment: " + (wait / 1000 + 1) + " s.");
            return;
        }
        last.put(uuid, now);
        cancel(uuid);
        switch (prank) {
            case SOUND -> sound(target, which == null ? SOUND_NAMES.get(random.nextInt(SOUND_NAMES.size())) : which);
            case SONG -> song(target, tune);
            case LAG -> lag(target);
            case BOOM -> boom(target);
            case BAN -> ban(target);
            case SPIN -> spin(target);
            case CHICKENS -> chickens(target);
            case VANISH -> vanish(target);
        }
        audit.record(sender.getName(), "troll." + prank.word(), target.getName(), "");
        Msg.ok(sender, "Pranked " + target.getName() + ": " + prank.word() + ".");
    }

    private void cancel(UUID uuid) {
        BukkitTask task = running.remove(uuid);
        if (task != null) task.cancel();
        Player p = Bukkit.getPlayer(uuid);
        if (p != null) HiddenItems.giveBack(p);
    }

    // ---- the pranks

    private void sound(Player p, String name) {
        Location behind = p.getLocation().subtract(p.getLocation().getDirection().setY(0).multiply(3));
        p.playSound(behind, SOUNDS.get(name), SoundCategory.MASTER, 1f, 1f);
    }

    private void song(Player p, Tune tune) {
        UUID uuid = p.getUniqueId();
        int[] at = {0, 0}; // note, ticks until it
        running.put(uuid, Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (at[1]-- > 0) return;
            if (!p.isOnline() || at[0] >= tune.notes().size()) {
                cancel(uuid);
                return;
            }
            Tune.Note note = tune.notes().get(at[0]++);
            p.playSound(p.getLocation(), "block.note_block.harp", SoundCategory.MASTER, 1f, note.pitch());
            at[1] = note.ticks() - 1;
        }, 0L, 1L));
    }

    /** Now and then puts them back where they stood a second ago, which is what a slow connection looks like. */
    private void lag(Player p) {
        UUID uuid = p.getUniqueId();
        long end = settings.getInt("troll.lag-seconds") * TICKS;
        Location[] before = {null};
        int[] tick = {0, TICKS + random.nextInt(TICKS)}; // passed, next jump
        running.put(uuid, Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            tick[0] += 4;
            if (!p.isOnline() || tick[0] > end || busy.apply(p) != null) {
                cancel(uuid);
                return;
            }
            if (tick[0] >= tick[1]) {
                tick[1] = tick[0] + TICKS + random.nextInt(TICKS);
                Location to = before[0];
                before[0] = null;
                if (to != null && standing(p) && to.getWorld() == p.getWorld() && to.distanceSquared(p.getLocation()) < 100 && safe(to)) {
                    to.setYaw(p.getLocation().getYaw());
                    to.setPitch(p.getLocation().getPitch());
                    p.teleport(to);
                }
            } else if (before[0] == null && tick[1] - tick[0] <= TICKS && standing(p)) {
                before[0] = p.getLocation();
            }
        }, 4L, 4L));
    }

    private void boom(Player p) {
        Location at = p.getLocation();
        p.playSound(at, "entity.generic.explode", SoundCategory.MASTER, 1f, 1f);
        p.spawnParticle(Particle.CLOUD, at.clone().add(0, 1, 0), 120, 1.5, 1, 1.5, 0.15);
        p.spawnParticle(Particle.FLAME, at.clone().add(0, 1, 0), 60, 1, 1, 1, 0.1);
    }

    private void ban(Player p) {
        UUID uuid = p.getUniqueId();
        p.showTitle(Title.title(Component.text("§cYou are banned"), Component.text("§7Reason: too good at this game")));
        p.playSound(p.getLocation(), "entity.wither.spawn", SoundCategory.MASTER, 0.6f, 1f);
        Msg.err(p, "You have been banned from this server.");
        running.put(uuid, Bukkit.getScheduler().runTaskLater(plugin, () -> {
            running.remove(uuid);
            if (!p.isOnline()) return;
            p.showTitle(Title.title(Component.text("§aJust kidding!"), Component.text("§7You are fine.")));
            Msg.ok(p, "Just kidding! Nobody banned you.");
        }, 5L * TICKS));
    }

    private void spin(Player p) {
        UUID uuid = p.getUniqueId();
        int[] passed = {0};
        running.put(uuid, Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            passed[0] += 2;
            if (!p.isOnline() || passed[0] > SPIN_TICKS || busy.apply(p) != null) {
                cancel(uuid);
                return;
            }
            if (!standing(p)) return;
            Location at = p.getLocation();
            at.setYaw(at.getYaw() + 30);
            p.teleport(at);
        }, 0L, 2L));
    }

    /** Baby chickens drop nothing, can't be hurt and are gone after a few seconds. */
    private void chickens(Player p) {
        List<Entity> mine = new ArrayList<>();
        for (int i = 0; i < CHICKENS; i++) {
            Location at = p.getLocation().add(random.nextDouble() * 6 - 3, 4 + random.nextDouble() * 4, random.nextDouble() * 6 - 3);
            if (!at.getBlock().isPassable()) continue;
            Chicken chicken = (Chicken) p.getWorld().spawnEntity(at, EntityType.CHICKEN);
            chicken.setBaby();
            chicken.setAgeLock(true);
            chicken.setInvulnerable(true);
            chicken.setPersistent(false);
            chicken.addScoreboardTag(TAG);
            mine.add(chicken);
        }
        chickens.addAll(mine);
        p.playSound(p.getLocation(), "entity.chicken.ambient", SoundCategory.MASTER, 1f, 1f);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            mine.forEach(Entity::remove);
            chickens.removeAll(mine);
        }, CHICKEN_SECONDS * (long) TICKS);
    }

    /** Their things are out of sight for a moment; {@link HiddenItems} keeps them safe whatever happens. */
    private void vanish(Player p) {
        UUID uuid = p.getUniqueId();
        if (!HiddenItems.hide(p)) return;
        p.playSound(p.getLocation(), "entity.item.pickup", SoundCategory.MASTER, 1f, 0.5f);
        Msg.err(p, "Where are your things?");
        running.put(uuid, Bukkit.getScheduler().runTaskLater(plugin, () -> {
            running.remove(uuid);
            if (p.isOnline()) HiddenItems.giveBack(p);
        }, settings.getInt("troll.vanish-seconds") * TICKS));
    }

    /** On the ground and on their own feet: the only time it is safe to move somebody. */
    @SuppressWarnings("deprecation") // isOnGround is what the client says; here that is good enough
    private static boolean standing(Player p) {
        return p.isOnGround() && !p.isFlying() && !p.isGliding() && !p.isInsideVehicle() && !p.isSleeping()
                && !p.isDead() && p.getGameMode() != GameMode.SPECTATOR;
    }

    /** Still room to stand there, and still something under the feet. */
    private static boolean safe(Location at) {
        Block feet = at.getBlock();
        Block under = at.clone().subtract(0, 0.2, 0).getBlock();
        return feet.getRelative(0, 1, 0).isPassable() && feet.getType() != Material.LAVA && feet.getType() != Material.FIRE
                && under.getType().isSolid() && under.getType() != Material.MAGMA_BLOCK;
    }

    // ---- menus: who, then what, then which one

    private void choosePlayer(Player staff) {
        List<MenuManager.Entry> entries = new ArrayList<>();
        for (Player target : Bukkit.getOnlinePlayers()) {
            if (!staff.canSee(target)) continue;
            UUID id = target.getUniqueId();
            ItemStack head = Items.make(Material.PLAYER_HEAD, 1, "§e" + target.getName(), List.of("§7Click to choose a prank"));
            if (head.getItemMeta() instanceof SkullMeta skull) {
                skull.setOwningPlayer(target);
                head.setItemMeta(skull);
            }
            entries.add(new MenuManager.Entry(head, click -> {
                Player now = Bukkit.getPlayer(id);
                if (now != null) choosePrank(staff, now);
                else staff.closeInventory();
            }));
        }
        entries.add(stopEntry(staff));
        MenuManager.openPaged(staff, "Troll whom?", entries, 0);
    }

    private void choosePrank(Player staff, Player target) {
        UUID id = target.getUniqueId();
        List<MenuManager.Entry> entries = new ArrayList<>();
        for (Prank prank : Prank.values()) {
            if (!settings.getBoolean(prank.key())) continue;
            boolean more = prank == Prank.SOUND || prank == Prank.SONG;
            entries.add(new MenuManager.Entry(Items.make(Material.valueOf(prank.icon()), 1, "§e" + prank.word(),
                    more ? List.of("§7" + prank.description(), "§eClick to choose which") : List.of("§7" + prank.description())), click -> {
                Player now = Bukkit.getPlayer(id);
                if (now == null) staff.closeInventory();
                else if (more) chooseWhich(staff, now, prank);
                else play(staff, now, prank, null); // the menu stays, for the next prank
            }));
        }
        entries.add(new MenuManager.Entry(Items.make(Material.ARROW, 1, "§7Somebody else", List.of()), click -> choosePlayer(staff)));
        entries.add(stopEntry(staff));
        MenuManager.openPaged(staff, "Troll " + target.getName(), entries, 0);
    }

    private void chooseWhich(Player staff, Player target, Prank prank) {
        UUID id = target.getUniqueId();
        List<String> names = prank == Prank.SOUND ? SOUND_NAMES : java.util.Arrays.stream(Tune.values()).map(Tune::word).toList();
        List<MenuManager.Entry> entries = new ArrayList<>();
        for (String name : names) {
            entries.add(new MenuManager.Entry(Items.make(prank == Prank.SOUND ? Material.NOTE_BLOCK : Material.JUKEBOX, 1, "§e" + name, List.of()), click -> {
                Player now = Bukkit.getPlayer(id);
                if (now != null) play(staff, now, prank, name);
                else staff.closeInventory();
            }));
        }
        entries.add(new MenuManager.Entry(Items.make(Material.ARROW, 1, "§7Back", List.of()), click -> {
            Player now = Bukkit.getPlayer(id);
            if (now != null) choosePrank(staff, now);
            else choosePlayer(staff);
        }));
        MenuManager.openPaged(staff, "Which " + prank.word() + "?", entries, 0);
    }

    private MenuManager.Entry stopEntry(Player staff) {
        return new MenuManager.Entry(Items.make(Material.BARRIER, 1, "§cStop all pranks", List.of()), click -> {
            staff.closeInventory();
            if (!staff.hasPermission(USE)) return;
            stopAll();
            Msg.ok(staff, "All pranks stopped.");
        });
    }

    // ---- events

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        cancel(event.getPlayer().getUniqueId());
    }

    /** No leads or name tags on the chickens: they are not here to stay. */
    @EventHandler(ignoreCancelled = true)
    public void onUse(PlayerInteractEntityEvent event) {
        if (event.getRightClicked().getScoreboardTags().contains(TAG)) event.setCancelled(true);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(USE)) return List.of();
        if (args.length == 1) return Lookup.matching(sender instanceof Player player ? Lookup.visibleTo(player) : Lookup.onlineNames(), args);
        if (args.length == 2) {
            List<String> words = new ArrayList<>(java.util.Arrays.stream(Prank.values()).map(Prank::word).toList());
            words.add("stop");
            return Lookup.matching(words, args);
        }
        if (args.length == 3 && args[1].equalsIgnoreCase("sound")) return Lookup.matching(SOUND_NAMES, args);
        if (args.length == 3 && args[1].equalsIgnoreCase("song")) return Lookup.matching(java.util.Arrays.stream(Tune.values()).map(Tune::word).toList(), args);
        return List.of();
    }
}
