package com.mcserver.discordbot.game.twist;

import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/** The world a {@link Twist} plays in, with its Nether and End, and small helpers that twists share. Main thread only. */
public final class Stage {

    private final Plugin plugin;
    private final SettingsService settings;
    private final List<String> worlds;
    private final Predicate<Player> settled;
    private final BooleanSupplier on;

    /** @param settled the player has their items of this world @param on the twist still runs */
    Stage(Plugin plugin, SettingsService settings, List<String> worlds, Predicate<Player> settled, BooleanSupplier on) {
        this.plugin = plugin;
        this.settings = settings;
        this.worlds = worlds;
        this.settled = settled;
        this.on = on;
    }

    public Plugin plugin() {
        return plugin;
    }

    /** A number from the settings of the module {@code twists}. */
    public int number(String key) {
        return (int) settings.getInt("twists." + key);
    }

    public boolean has(String world) {
        return worlds.contains(world);
    }

    /** Everyone in the world, also staff who fly around in creative mode. */
    public List<Player> everyone() {
        List<Player> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) if (has(p.getWorld().getName()) && settled.test(p)) out.add(p);
        return out;
    }

    /** Those who really play here: alive, and in survival or adventure mode. */
    public List<Player> players() {
        return everyone().stream().filter(this::plays).toList();
    }

    public boolean plays(Player p) {
        return !p.isDead() && has(p.getWorld().getName()) && settled.test(p) && (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE);
    }

    /** Runs something after some ticks (20 are a second), unless the twist ended meanwhile. */
    public void later(int ticks, Runnable what) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (on.getAsBoolean()) what.run();
        }, ticks);
    }

    /** Tells everyone in the world something in the chat. */
    public void tell(String text) {
        for (Player p : everyone()) Msg.info(p, text);
    }

    /** A short line above the hotbar, gone after two seconds. */
    public void hint(Player p, String text) {
        p.sendActionBar(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection().deserialize(Msg.tr(p, text)));
    }

    public int chance(int below) {
        return ThreadLocalRandom.current().nextInt(below);
    }

    public <T> T any(List<T> list) {
        return list.get(chance(list.size()));
    }

    /**
     * The block a player stands on. Null while they jump, swim, climb, ride, glide or sleep. At the edge of a block it is
     * the one that carries them, not the air below the middle of their feet.
     */
    public Block floor(Player p) {
        if (!onGround(p) || p.isInsideVehicle() || p.isSleeping() || p.isInWater() || p.isClimbing()) return null;
        double half = p.getWidth() / 2 - 0.01;
        Location at = p.getLocation().subtract(0, 0.1, 0);
        Block middle = at.getBlock();
        if (middle.isSolid()) return middle;
        for (double x : new double[] {-half, half}) {
            for (double z : new double[] {-half, half}) {
                Block corner = at.clone().add(x, 0, z).getBlock();
                if (corner.isSolid()) return corner;
            }
        }
        return null;
    }

    @SuppressWarnings("deprecation") // what the client says is good enough here
    private static boolean onGround(Player p) {
        return p.isOnGround();
    }

    /** True for ground that lies there by nature: earth, stone, sand, snow and what the Nether and the End are made of. */
    static boolean natural(Block b) {
        org.bukkit.Material m = b.getType();
        return Tag.DIRT.isTagged(m) || Tag.SAND.isTagged(m) || Tag.BASE_STONE_OVERWORLD.isTagged(m) || Tag.BASE_STONE_NETHER.isTagged(m) || Tag.NYLIUM.isTagged(m)
                || Tag.TERRACOTTA.isTagged(m) || Tag.STONE_ORE_REPLACEABLES.isTagged(m) || Tag.SNOW.isTagged(m) || Tag.ICE.isTagged(m)
                || switch (m) {
                    case GRAVEL, CLAY, SANDSTONE, RED_SANDSTONE, CALCITE, DRIPSTONE_BLOCK, SOUL_SAND, SOUL_SOIL, END_STONE, DIRT_PATH, FARMLAND -> true;
                    default -> false;
                };
    }

    /** "1 minute", "5 minutes". */
    static String minutes(int n) {
        return n + (n == 1 ? " minute" : " minutes");
    }
}
