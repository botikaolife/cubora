package com.mcserver.discordbot.game.hub;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The endless parkour: every player gets a course of their own in the air above the start plate. The next blocks
 * appear as they land and the ones behind them vanish. Whoever falls is back at the start with their number. Main thread.
 */
final class EndlessParkour implements Listener {

    /** Blocks that are there before the player needs them, and kept behind them. */
    private static final int AHEAD = 2;
    private static final int BEHIND = 1;
    private static final int TOP = 10;
    private static final Set<String> HELPS = Set.of("speed", "jump_boost", "slow_falling", "levitation");
    private static final List<List<Material>> LOOKS = List.of(
            List.of(Material.LIGHT_BLUE_CONCRETE, Material.BLUE_CONCRETE, Material.CYAN_CONCRETE, Material.PURPLE_CONCRETE),
            List.of(Material.LIME_CONCRETE, Material.YELLOW_CONCRETE, Material.ORANGE_CONCRETE, Material.RED_CONCRETE, Material.MAGENTA_CONCRETE),
            List.of(Material.CHERRY_PLANKS, Material.PINK_TERRACOTTA, Material.PINK_CONCRETE, Material.WHITE_CONCRETE),
            List.of(Material.AMETHYST_BLOCK, Material.PURPUR_BLOCK, Material.OBSIDIAN, Material.CRYING_OBSIDIAN),
            List.of(Material.PRISMARINE, Material.PRISMARINE_BRICKS, Material.DARK_PRISMARINE, Material.SEA_LANTERN),
            List.of(Material.COPPER_BLOCK, Material.GOLD_BLOCK, Material.QUARTZ_BLOCK, Material.POLISHED_DEEPSLATE));

    private static final class Run {
        final Player player;
        final World world;
        final JumpCourse course;
        final List<Material> look;
        /** Oldest first. The player is on {@code on}; what comes after it is ahead. */
        final Deque<JumpCourse.Cell> blocks = new ArrayDeque<>();
        JumpCourse.Cell on;
        int jumps;
        int best;
        boolean told;

        Run(Player player, World world, JumpCourse course, List<Material> look) {
            this.player = player;
            this.world = world;
            this.course = course;
            this.look = look;
        }
    }

    private final Plugin plugin;
    private final Database db;
    private final HubStore store;
    private final SettingsService settings;
    private final Supplier<Location> start;
    private final Random random = new Random();
    private final Map<UUID, Run> runs = new HashMap<>();

    /** True while they are jumping: nothing should move them then. */
    boolean running(UUID player) {
        return runs.containsKey(player);
    }
    private List<HubStore.Best> top = List.of();
    private boolean moving;

    /** @param start the start plate, or null when there is none */
    EndlessParkour(Plugin plugin, Database db, HubStore store, SettingsService settings, Supplier<Location> start) {
        this.plugin = plugin;
        this.db = db;
        this.store = store;
        this.settings = settings;
        this.start = start;
    }

    /** While the module starts: reads the records and removes blocks a crash left behind. */
    void load() {
        top = store.top(TOP);
        clearLeftovers();
    }

    /** Only worlds that are loaded; a block that is something else by now was changed by somebody and stays. */
    void clearLeftovers() {
        for (World w : Bukkit.getWorlds()) {
            for (JumpCourse.Cell c : store.standing(w.getName())) {
                Block b = w.getBlockAt(c.x(), c.y(), c.z());
                if (LOOKS.stream().anyMatch(l -> l.contains(b.getType()))) b.setType(Material.AIR, false);
                store.standing(w.getName(), c, false);
            }
        }
    }

    List<HubStore.Best> top() {
        return top;
    }

    boolean runs(Player p) {
        return runs.containsKey(p.getUniqueId());
    }

    /** Begins a run. Answers why not, or null. */
    String start(Player p) {
        Location plate = start.get();
        if (!settings.getBoolean("hub.parkour") || plate == null) return "The endless parkour is closed right now.";
        if (runs(p)) return "You are already on the parkour.";
        String helped = helped(p);
        if (helped != null) return helped;
        JumpCourse course = new JumpCourse(new JumpCourse.Cell(plate.getBlockX(), plate.getBlockY(), plate.getBlockZ()), random);
        Run r = new Run(p, plate.getWorld(), course, LOOKS.get(random.nextInt(LOOKS.size())));
        JumpCourse.Cell first = course.first(c -> free(r, c));
        if (first == null) return "The parkour is full right now. Try again in a moment.";
        runs.put(p.getUniqueId(), r);
        r.on = first;
        place(r, first);
        for (int i = 0; i < AHEAD; i++) grow(r);
        Location at = new Location(r.world, first.x() + 0.5, first.y() + 1, first.z() + 0.5);
        JumpCourse.Cell next = r.blocks.stream().skip(1).findFirst().orElse(first);
        at.setDirection(new org.bukkit.util.Vector(next.x() - first.x(), next.y() - first.y() - 0.8, next.z() - first.z()));
        if (!move(p, at)) {
            end(r, false);
            return "You can't start the parkour right now.";
        }
        Msg.info(p, "Jump from block to block. New ones appear by themselves. How far can you get?");
        Tasks.db(plugin, db, () -> store.best(p.getUniqueId()), best -> {
            if (best != null) r.best = best;
        });
        return null;
    }

    /** What would make it too easy, or null. */
    private static String helped(Player p) {
        if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR || p.isFlying() || p.isGliding()) return "The parkour is only for players who can't fly right now.";
        if (p.isInsideVehicle()) return "Get off first.";
        if (p.getWalkSpeed() > 0.21f) return "You are too fast for the parkour right now.";
        for (PotionEffect e : p.getActivePotionEffects()) if (HELPS.contains(e.getType().getKey().getKey())) return "Wait until your potion effects are over.";
        return null;
    }

    private boolean move(Player p, Location to) {
        moving = true;
        try {
            p.setFallDistance(0);
            return p.teleport(to);
        } finally {
            moving = false;
        }
    }

    // ---- blocks

    /** Air with room to stand and jump, and away from everyone's blocks. */
    private boolean free(Run mine, JumpCourse.Cell c) {
        if (c.y() < mine.world.getMinHeight() || c.y() + 4 >= mine.world.getMaxHeight()) return false;
        for (Run r : runs.values()) {
            if (r.world != mine.world) continue;
            for (JumpCourse.Cell b : r.blocks) {
                if (r == mine && b.equals(last(r))) continue;
                if (Math.max(Math.abs(b.x() - c.x()), Math.abs(b.z() - c.z())) <= (r == mine ? 1 : 4) && Math.abs(b.y() - c.y()) <= 5) return false;
            }
        }
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) for (int y = 0; y <= 4; y++) if (!mine.world.getBlockAt(c.x() + x, c.y() + y, c.z() + z).getType().isAir()
                    && !mine.blocks.contains(new JumpCourse.Cell(c.x() + x, c.y() + y, c.z() + z))) return false;
        }
        return true;
    }

    private static JumpCourse.Cell last(Run r) {
        return r.blocks.peekLast();
    }

    private void place(Run r, JumpCourse.Cell c) {
        r.blocks.addLast(c);
        r.world.getBlockAt(c.x(), c.y(), c.z()).setType(r.look.get(random.nextInt(r.look.size())), false);
        r.world.spawnParticle(Particle.END_ROD, c.x() + 0.5, c.y() + 0.5, c.z() + 0.5, 6, 0.4, 0.4, 0.4, 0.01);
        String world = r.world.getName();
        db.async(() -> store.standing(world, c, true));
    }

    private void remove(Run r, JumpCourse.Cell c) {
        r.world.getBlockAt(c.x(), c.y(), c.z()).setType(Material.AIR, false);
        String world = r.world.getName();
        db.async(() -> store.standing(world, c, false));
    }

    private void grow(Run r) {
        JumpCourse.Cell next = r.course.next(last(r), r.jumps, c -> free(r, c));
        if (next != null) place(r, next);
    }

    // ---- the run

    /** Every tick. */
    void tick() {
        for (Run r : List.copyOf(runs.values())) {
            Player p = r.player;
            String helped = helped(p);
            if (helped != null) {
                Msg.err(p, helped);
                end(r, true);
                continue;
            }
            Location at = p.getLocation();
            if (!at.getWorld().equals(r.world)) {
                end(r, false);
                continue;
            }
            int lowest = r.blocks.stream().mapToInt(JumpCourse.Cell::y).min().orElse(r.on.y());
            if (at.getY() < Math.min(lowest, r.on.y()) - 0.6 || Math.hypot(at.getX() - r.on.x(), at.getZ() - r.on.z()) > 14) {
                end(r, true);
                continue;
            }
            land(r, at);
        }
    }

    private static boolean standsOn(Player p, Location at, JumpCourse.Cell c) {
        double up = at.getY() - c.y() - 1;
        // Half a block and half a player: feet still hold on beyond the edge.
        return Math.abs(at.getX() - c.x() - 0.5) < 0.81 && Math.abs(at.getZ() - c.z() - 0.5) < 0.81 && up > -0.01 && (up < 0.01 || up < 0.2 && ((org.bukkit.entity.Entity) p).isOnGround());
    }

    private void land(Run r, Location at) {
        List<JumpCourse.Cell> all = new ArrayList<>(r.blocks);
        int now = all.indexOf(r.on);
        for (int i = all.size() - 1; i > now; i--) {
            if (!standsOn(r.player, at, all.get(i))) continue;
            r.jumps += i - now;
            r.on = all.get(i);
            for (int old = 0; old < i - BEHIND; old++) {
                remove(r, all.get(old));
                r.blocks.removeFirst();
            }
            for (int n = all.size() - 1 - i; n < AHEAD; n++) grow(r);
            landed(r);
            return;
        }
        // Someone's block was in the way when it should have grown.
        if (now == all.size() - 1) grow(r);
    }

    private void landed(Run r) {
        Player p = r.player;
        p.playSound(p.getLocation(), "minecraft:block.note_block.pling", 0.7f, (float) Math.pow(2, (r.jumps % 25 - 12) / 12.0));
        p.sendActionBar(LegacyComponentSerializer.legacySection().deserialize("§b§l" + r.jumps + (r.best > 0 ? "  §7" + Msg.tr(p, "Best: " + Math.max(r.best, r.jumps)) : "")));
        if (r.best > 0 && r.jumps > r.best && !r.told) {
            r.told = true;
            p.playSound(p.getLocation(), "minecraft:entity.player.levelup", 1f, 1.2f);
            Msg.ok(p, "You beat your own best! Keep going.");
        }
    }

    /** {@code back}: takes the player to the start. */
    private void end(Run r, boolean back) {
        if (runs.remove(r.player.getUniqueId()) == null) return;
        for (JumpCourse.Cell c : r.blocks) remove(r, c);
        Location plate = start.get();
        if (back && plate != null) {
            Location to = plate.clone().add(0.5, 0, 3.5);
            to.setYaw(180);
            to.setPitch(0);
            move(r.player, to);
        }
        if (r.jumps == 0) return;
        Player p = r.player;
        p.playSound(p.getLocation(), "minecraft:block.note_block.bass", 1f, 0.8f);
        Msg.ok(p, "You made " + r.jumps + (r.jumps == 1 ? " jump." : " jumps.") + (r.jumps > r.best && r.best > 0 ? " That is your new best!" : r.best > 0 ? " Your best is " + r.best + "." : ""));
        int record = top.isEmpty() ? 0 : top.get(0).jumps();
        int jumps = r.jumps;
        long now = Instant.now().getEpochSecond();
        Tasks.db(plugin, db, () -> {
            store.ran(p.getUniqueId(), p.getName(), jumps, now);
            return store.top(TOP);
        }, best -> {
            if (best != null) top = best;
        });
        if (record > 0 && jumps > record && settings.getBoolean("hub.parkour-announce")) {
            for (Player other : r.world.getPlayers()) Msg.info(other, p.getName() + " set a new parkour record: " + jumps + " jumps!");
        }
    }

    /** Ends a run where the player is. */
    void leave(Player p, boolean back) {
        Run r = runs.get(p.getUniqueId());
        if (r != null) end(r, back);
    }

    void stop() {
        for (Run r : List.copyOf(runs.values())) end(r, true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        if (!moving) leave(e.getPlayer(), false);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        leave(e.getPlayer(), true);
    }
}
