package com.mcserver.discordbot.game.arena;

import com.mcserver.discordbot.compat.ServerCompat;
import com.mcserver.discordbot.game.mode.KeptState;
import com.mcserver.discordbot.game.util.Msg;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * One match, from taking the players' things to giving them back. The module ticks it every server tick and passes on
 * what players do; nobody ever really dies in here. Main thread only.
 */
public final class Match {

    public enum Phase { PREPARING, COUNTDOWN, RUNNING, OVER }

    /** What a finished match was. {@code decided} is false when it was called off, and then nobody placed. */
    public record Result(Arena arena, boolean decided, Standing standing, Map<UUID, String> names, Map<UUID, Long> times, long seconds, Long eventId) { }

    private static final int END_TICKS = 80;
    /** Ticks a TNT Run block holds after someone stepped on it. */
    private static final int CRUMBLE_TICKS = 7;
    private static final double SPECTATE_MARGIN = 12;

    public final Arena arena;
    final Long eventId;
    private final PlayerKeeper keeper;
    private final int countdown;
    private final int hideSeconds;
    private final boolean watchAfterOut;
    private final Consumer<Result> done;
    private final Region region;
    private final World world;

    /** Everyone who was let in, with their name; stays complete until the end. */
    private final Map<UUID, String> names = new LinkedHashMap<>();
    /** Players still inside: playing, seeking or watching after going out. */
    private final Set<UUID> inside = new HashSet<>();
    private final Set<UUID> watchers = new HashSet<>();
    private final Set<UUID> seekers = new HashSet<>();
    private final Map<UUID, Location> starts = new HashMap<>();
    private final Map<UUID, Integer> reached = new HashMap<>();
    private final Map<UUID, Long> times = new HashMap<>();
    /** Floor blocks taken out, and TNT Run blocks about to go with the tick they go at. */
    private final Set<Block> broken = new HashSet<>();
    private final Map<Block, Integer> crumbling = new HashMap<>();
    private Standing standing;
    private Phase phase = Phase.PREPARING;
    private int expected;
    private int ticks;
    private long startedAt;
    private Result result;

    Match(Arena arena, World world, Long eventId, PlayerKeeper keeper, int countdown, int hideSeconds, boolean watchAfterOut, Consumer<Result> done) {
        this.arena = arena;
        this.world = world;
        this.eventId = eventId;
        this.keeper = keeper;
        this.countdown = countdown;
        this.hideSeconds = hideSeconds;
        this.watchAfterOut = watchAfterOut;
        this.done = done;
        this.region = arena.region();
    }

    public Phase phase() {
        return phase;
    }

    public boolean has(UUID player) {
        return inside.contains(player) || watchers.contains(player);
    }

    /** Takes part right now, as a player or seeker and not as someone watching. */
    boolean plays(UUID player) {
        return inside.contains(player) && (seekers.contains(player) || standing != null && standing.isIn(player));
    }

    public int playing() {
        return standing == null ? expected : standing.alive().size();
    }

    // ---- beginning

    /** Takes everyone in, one by one as their things are stored, and starts the countdown when all have been handled. */
    void prepare(List<Player> players) {
        expected = players.size();
        int[] open = {players.size()};
        for (Player p : players) {
            keeper.enter(p, ok -> {
                if (ok && phase == Phase.PREPARING) {
                    names.put(p.getUniqueId(), p.getName());
                    inside.add(p.getUniqueId());
                    place(p, inside.size() - 1);
                } else if (ok) {
                    keeper.leave(p); // the match was called off meanwhile
                } else if (p.isOnline()) {
                    Msg.err(p, "Your items could not be put aside, so you can't play right now.");
                }
                if (--open[0] == 0 && phase == Phase.PREPARING) begin();
            });
        }
    }

    private void place(Player p, int n) {
        Location at = arena.spawns.get(n % arena.spawns.size()).toLocation();
        starts.put(p.getUniqueId(), at);
        fresh(p, GameMode.SURVIVAL);
        keeper.move(p, at);
    }

    /** Full health and food, and nothing in the inventory. */
    private static void fresh(Player p, GameMode mode) {
        KeptState.clear(p);
        AttributeInstance max = p.getAttribute(ServerCompat.maxHealth());
        p.setHealth(max == null ? 20 : max.getValue());
        p.setFoodLevel(20);
        p.setSaturation(5);
        p.setFireTicks(0);
        p.setFreezeTicks(0);
        p.setAllowFlight(false);
        p.setGameMode(mode);
    }

    private void begin() {
        for (UUID u : List.copyOf(inside)) if (Bukkit.getPlayer(u) == null) inside.remove(u);
        // In an event the bracket decides how many meet, so only the game's own minimum counts.
        if (inside.size() < (eventId == null ? arena.min : arena.game.min)) {
            callOff("not enough players were ready");
            return;
        }
        standing = new Standing(arena.game, inside);
        phase = Phase.COUNTDOWN;
        ticks = 0;
        if (arena.game == GameKind.HIDESEEK) {
            List<UUID> draw = new ArrayList<>(inside);
            Collections.shuffle(draw);
            for (UUID u : draw.subList(0, Standing.seekersFor(draw.size()))) {
                standing.seeker(u);
                seekers.add(u);
            }
        }
        for (Player p : here()) {
            if (arena.game.fights()) equip(p);
            title(p, "§b" + arena.game.label, "§7" + (seekers.contains(p.getUniqueId()) ? "You seek. Hit everyone you find." : arena.game.how), 60);
        }
    }

    private void equip(Player p) {
        if (!arena.kit.isEmpty()) {
            try {
                p.getInventory().setContents(KeptState.decode(arena.kit).items());
                return;
            } catch (IOException | ClassNotFoundException | RuntimeException e) {
                Bukkit.getLogger().warning("[Minecord] The kit of arena " + arena.name + " could not be read, so the built-in one is used: " + e);
            }
        }
        p.getInventory().setItem(EquipmentSlot.HEAD, new ItemStack(Material.IRON_HELMET));
        p.getInventory().setItem(EquipmentSlot.CHEST, new ItemStack(Material.IRON_CHESTPLATE));
        p.getInventory().setItem(EquipmentSlot.LEGS, new ItemStack(Material.IRON_LEGGINGS));
        p.getInventory().setItem(EquipmentSlot.FEET, new ItemStack(Material.IRON_BOOTS));
        p.getInventory().addItem(new ItemStack(Material.IRON_SWORD), new ItemStack(Material.BOW), new ItemStack(Material.GOLDEN_APPLE, 2), new ItemStack(Material.ARROW, 16));
    }

    /** Lets someone in who only wants to look. */
    void watch(Player p) {
        keeper.enter(p, ok -> {
            if (!ok) {
                if (p.isOnline()) Msg.err(p, "Your items could not be put aside, so you can't watch right now.");
            } else if (phase == Phase.OVER || phase == Phase.PREPARING) {
                keeper.leave(p);
            } else {
                watchers.add(p.getUniqueId());
                look(p);
                Msg.info(p, "You are watching " + arena.name + ". /arena leave brings you back.");
            }
        });
    }

    private void look(Player p) {
        fresh(p, GameMode.SPECTATOR);
        keeper.move(p, watchSpot());
    }

    private Location watchSpot() {
        Location at = arena.watch == null ? null : arena.watch.toLocation();
        return at != null ? at : arena.spawns.get(0).toLocation().add(0, 3, 0);
    }

    // ---- every tick

    void tick() {
        ticks++;
        switch (phase) {
            case COUNTDOWN -> count();
            case RUNNING -> run();
            case OVER -> { if (ticks >= END_TICKS) close(); }
            default -> { }
        }
    }

    private void count() {
        for (Player p : here()) {
            Location start = starts.get(p.getUniqueId());
            Location at = p.getLocation();
            if (start == null || !plays(p.getUniqueId())) continue;
            if (at.getWorld() != start.getWorld() || Math.abs(at.getX() - start.getX()) > 0.7 || Math.abs(at.getZ() - start.getZ()) > 0.7 || at.getY() < start.getY() - 2) {
                Location back = start.clone();
                back.setYaw(at.getYaw());
                back.setPitch(at.getPitch());
                keeper.move(p, back);
            }
        }
        if (standing.decided(seekers.size()) && arena.game != GameKind.PARKOUR || standing.alive().isEmpty()) {
            callOff("too few players are left");
            return;
        }
        int left = countdown - ticks / 20;
        if (ticks % 20 != 0) return;
        if (left > 0) {
            if (left <= 5) for (Player p : here()) {
                title(p, "§e" + left, "", 20);
                sound(p, "minecraft:block.note_block.hat", 1);
            }
            return;
        }
        phase = Phase.RUNNING;
        ticks = 0;
        startedAt = System.currentTimeMillis();
        for (Player p : here()) {
            title(p, arena.game == GameKind.HIDESEEK && !seekers.contains(p.getUniqueId()) ? "§aHide!" : "§aGo!", "", 20);
            sound(p, "minecraft:block.note_block.pling", 2);
        }
        if (arena.game == GameKind.HIDESEEK && hideSeconds > 0) {
            for (UUID u : seekers) blind(Bukkit.getPlayer(u));
            say("The seekers come in " + hideSeconds + " seconds. Sneak so your name does not give you away.");
        }
    }

    private void blind(Player p) {
        if (p != null) p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, hideSeconds * 20, 1, false, false));
    }

    private boolean hiding() {
        return arena.game == GameKind.HIDESEEK && ticks < hideSeconds * 20;
    }

    private void run() {
        for (Player p : here()) {
            if (phase != Phase.RUNNING) return; // the one before decided it
            UUID u = p.getUniqueId();
            Location at = p.getLocation();
            boolean in = at.getWorld() == world;
            if (!plays(u)) {
                if (!in || !region.near(at.getX(), at.getY(), at.getZ(), SPECTATE_MARGIN)) keeper.move(p, watchSpot());
                continue;
            }
            if (hiding() && seekers.contains(u)) {
                Location start = starts.get(u);
                if (!in || at.distanceSquared(start) > 1) keeper.move(p, start);
                continue;
            }
            boolean left = !in || !region.near(at.getX(), at.getY(), at.getZ(), 1);
            boolean fell = arena.game.falls() && (at.getY() < arena.outHeight() || inLiquid(p));
            if (arena.game == GameKind.PARKOUR) {
                if (left || fell) backToCheckpoint(p);
                else parkour(p, at);
            } else if (arena.game == GameKind.HIDESEEK) {
                if (left) keeper.move(p, starts.get(u));
            } else if (left || fell) {
                out(p, fell ? "fell" : "left the arena");
            } else if (arena.game == GameKind.TNTRUN) {
                step(p);
            }
        }
        crumble();
        if (phase != Phase.RUNNING) return;
        if (arena.game == GameKind.HIDESEEK && !hiding() && ticks % 400 == 0) {
            for (UUID u : standing.alive()) {
                Player p = Bukkit.getPlayer(u);
                if (p != null) world.playSound(p.getLocation(), "minecraft:entity.chicken.ambient", 1.5f, 1f);
            }
        }
        long left = arena.seconds + (arena.game == GameKind.HIDESEEK ? hideSeconds : 0) - ticks / 20;
        if (ticks % 20 == 0) {
            if (left == 60 || left == 30 || left == 10) say(left + " seconds left.");
            Component bar = Component.text(standing.alive().size() + (arena.game == GameKind.HIDESEEK ? " hiding" : " left") + "  |  " + left / 60 + ":" + (left % 60 < 10 ? "0" : "") + left % 60);
            for (Player p : here()) p.sendActionBar(bar);
        }
        if (left <= 0) timeUp();
        else check();
    }

    private static boolean inLiquid(Player p) {
        return p.isInWater() || p.isInLava();
    }

    /** TNT Run: the blocks the player's feet rest on start to go. */
    private void step(Player p) {
        BoundingBox feet = p.getBoundingBox();
        int y = (int) Math.floor(feet.getMinY() - 0.1);
        for (double x : new double[] {feet.getMinX(), feet.getMaxX()}) {
            for (double z : new double[] {feet.getMinZ(), feet.getMaxZ()}) {
                Block b = world.getBlockAt((int) Math.floor(x), y, (int) Math.floor(z));
                if (isFloor(b)) crumbling.putIfAbsent(b, ticks + CRUMBLE_TICKS);
            }
        }
    }

    private void crumble() {
        if (crumbling.isEmpty()) return;
        crumbling.entrySet().removeIf(e -> {
            if (e.getValue() > ticks) return false;
            take(e.getKey());
            return true;
        });
    }

    private boolean isFloor(Block b) {
        return arena.floor != null && b.getWorld() == world && arena.floor.has(b.getX(), b.getY(), b.getZ()) && !b.getType().isAir();
    }

    private void take(Block b) {
        broken.add(b);
        b.setType(Material.AIR, false);
    }

    // ---- parkour

    private void parkour(Player p, Location at) {
        UUID u = p.getUniqueId();
        int next = reached.getOrDefault(u, 0);
        if (next < arena.checkpoints.size()) {
            // A checkpoint may be skipped when a later one is reached another way, but never the other way round.
            for (int i = arena.checkpoints.size() - 1; i >= next; i--) {
                if (!on(at, arena.checkpoints.get(i))) continue;
                reached.put(u, i + 1);
                Msg.ok(p, "Checkpoint " + (i + 1) + " of " + arena.checkpoints.size() + ".");
                sound(p, "minecraft:entity.experience_orb.pickup", 1);
                return;
            }
        }
        if (!on(at, arena.finish)) return;
        if (reached.getOrDefault(u, 0) < arena.checkpoints.size()) {
            if (ticks % 40 == 0) Msg.err(p, "You still have to pass the last checkpoint.");
            return;
        }
        long time = System.currentTimeMillis() - startedAt;
        times.put(u, time);
        standing.finish(u);
        say(p.getName() + " finished in " + seconds(time) + ".");
        sound(p, "minecraft:entity.player.levelup", 1);
        if (!standing.alive().isEmpty()) retire(p);
    }

    public static String seconds(long millis) {
        return String.format(java.util.Locale.ROOT, "%.2f seconds", millis / 1000.0);
    }

    private static boolean on(Location at, int[] block) {
        return at.getBlockX() == block[0] && at.getBlockZ() == block[2] && at.getY() >= block[1] - 0.1 && at.getY() < block[1] + 2;
    }

    private void backToCheckpoint(Player p) {
        int n = reached.getOrDefault(p.getUniqueId(), 0);
        Location to = starts.get(p.getUniqueId()).clone();
        if (n > 0) {
            int[] c = arena.checkpoints.get(n - 1);
            to = new Location(world, c[0] + 0.5, c[1], c[2] + 0.5);
        }
        to.setYaw(p.getLocation().getYaw());
        to.setPitch(p.getLocation().getPitch());
        keeper.move(p, to);
        p.setFireTicks(0);
    }

    // ---- what players do, called by the listener

    /** Left click on a block. */
    void hitBlock(Player p, Block b) {
        if (phase == Phase.RUNNING && arena.game == GameKind.SPLEEF && standing.isIn(p.getUniqueId()) && isFloor(b)) {
            take(b);
            sound(p, "minecraft:block.snow.break", 1);
        }
    }

    /** True when {@code attacker} may hurt or push {@code victim} now. */
    boolean mayHit(Player attacker, Player victim) {
        return phase == Phase.RUNNING && attacker != victim && standing.isIn(attacker.getUniqueId()) && standing.isIn(victim.getUniqueId())
                && (arena.game.fights() || arena.game == GameKind.SUMO);
    }

    /** True when this player can lose health now. */
    boolean hurts(Player victim) {
        return phase == Phase.RUNNING && arena.game.fights() && standing.isIn(victim.getUniqueId());
    }

    /** A seeker touched someone. */
    void found(Player seeker, Player hider) {
        if (phase != Phase.RUNNING || arena.game != GameKind.HIDESEEK || hiding()) return;
        if (!seekers.contains(seeker.getUniqueId()) || !standing.out(hider.getUniqueId())) return;
        seekers.add(hider.getUniqueId());
        say(seeker.getName() + " found " + hider.getName() + ". " + standing.alive().size() + " still hiding.");
        title(hider, "§cFound!", "§7Now you seek too.", 40);
        check();
    }

    /** The player would have died. */
    void lethal(Player p, Player by) {
        if (phase == Phase.RUNNING && standing.isIn(p.getUniqueId()) && arena.game == GameKind.PARKOUR) backToCheckpoint(p);
        else if (phase == Phase.RUNNING && standing.isIn(p.getUniqueId()) && arena.game != GameKind.HIDESEEK) out(p, by == null ? "is out" : "was beaten by " + by.getName());
        else keeper.move(p, starts.getOrDefault(p.getUniqueId(), watchSpot()));
    }

    private void out(Player p, String how) {
        if (!standing.out(p.getUniqueId())) return;
        say(p.getName() + " " + how + ". " + standing.alive().size() + " left.");
        sound(p, "minecraft:entity.villager.no", 1);
        retire(p);
        check();
    }

    /** Out or finished: the player watches the rest, or goes home. */
    private void retire(Player p) {
        if (watchAfterOut || standing.decided(seekers.size())) look(p);
        else send(p);
    }

    private void send(Player p) {
        inside.remove(p.getUniqueId());
        watchers.remove(p.getUniqueId());
        keeper.leave(p);
    }

    /** /arena leave, or any other way out by choice. */
    void leave(Player p) {
        forget(p);
        keeper.leave(p);
    }

    /** The player is gone (quit, or leaving): counts as going out. The keeper sees to their things. */
    void forget(Player p) {
        UUID u = p.getUniqueId();
        watchers.remove(u);
        boolean played = plays(u);
        inside.remove(u);
        seekers.remove(u);
        if (standing == null || phase == Phase.OVER) return;
        standing.drop(u);
        if (played) say(p.getName() + " left.");
        if (phase == Phase.RUNNING) check();
    }

    // ---- ending

    private void check() {
        if (phase == Phase.RUNNING && standing.decided(seekers.size())) finish();
    }

    private void timeUp() {
        if (arena.game.fights() && standing.alive().size() > 1) {
            // Whoever has the most health left wins; equal health is a draw.
            List<Player> left = new ArrayList<>();
            for (UUID u : standing.alive()) if (Bukkit.getPlayer(u) != null) left.add(Bukkit.getPlayer(u));
            left.sort((a, b) -> Double.compare(a.getHealth(), b.getHealth()));
            if (left.size() > 1 && left.get(left.size() - 1).getHealth() > left.get(left.size() - 2).getHealth()) {
                for (Player p : left.subList(0, left.size() - 1)) standing.out(p.getUniqueId());
                say("Time is up. The player with the most health wins.");
            }
        }
        finish();
    }

    private void finish() {
        phase = Phase.OVER;
        ticks = 0;
        List<UUID> winners = standing.winners();
        String text = winners.isEmpty() ? (arena.game == GameKind.PARKOUR ? "Nobody finished" : "Draw") : String.join(", ", winners.stream().map(names::get).toList()) + (winners.size() == 1 ? " wins" : " win");
        for (Player p : here()) {
            title(p, winners.contains(p.getUniqueId()) ? "§6Victory!" : "§e" + text, winners.contains(p.getUniqueId()) ? "" : "§7" + arena.game.label, 60);
        }
        say(text + ".");
        result = new Result(arena, true, standing, Map.copyOf(names), Map.copyOf(times), (System.currentTimeMillis() - startedAt) / 1000, eventId);
    }

    /** Ends the match now without a winner. */
    void callOff(String why) {
        if (phase != Phase.OVER) {
            say("The match was called off: " + why + ".");
            result = new Result(arena, false, standing, Map.copyOf(names), Map.of(), 0, eventId);
        }
        phase = Phase.OVER;
        close();
    }

    private boolean closed;

    /** Sends everyone home, puts the floor back and reports the result. */
    private void close() {
        if (closed) return;
        closed = true;
        for (Player p : here()) send(p);
        for (Block b : broken) b.setType(Material.valueOf(arena.floor.material), false);
        for (Entity e : world.getNearbyEntities(new BoundingBox(region.x1(), region.y1(), region.z1(), region.x2() + 1, region.y2() + 1, region.z2() + 1),
                x -> x instanceof Item || x instanceof Projectile)) e.remove();
        done.accept(result);
    }

    // ---- telling

    private List<Player> here() {
        List<Player> out = new ArrayList<>();
        for (UUID u : inside) if (Bukkit.getPlayer(u) != null) out.add(Bukkit.getPlayer(u));
        for (UUID u : watchers) if (Bukkit.getPlayer(u) != null) out.add(Bukkit.getPlayer(u));
        return out;
    }

    private void say(String text) {
        for (Player p : here()) Msg.info(p, text);
    }

    private static void sound(Player p, String key, float pitch) {
        p.playSound(p.getLocation(), key, 1f, pitch);
    }

    private static void title(Player p, String title, String sub, int ticks) {
        LegacyComponentSerializer s = LegacyComponentSerializer.legacySection();
        p.showTitle(Title.title(s.deserialize(title), s.deserialize(sub), Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(ticks * 50L), Duration.ofMillis(300))));
    }
}
