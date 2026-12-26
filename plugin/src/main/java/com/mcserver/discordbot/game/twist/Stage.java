package com.mcserver.discordbot.game.twist;

import com.mcserver.discordbot.game.group.Clickable;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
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
    private final java.util.function.Consumer<String> over;

    /** @param settled the player has their items of this world @param on the twist still runs */
    Stage(Plugin plugin, SettingsService settings, List<String> worlds, Predicate<Player> settled, BooleanSupplier on, java.util.function.Consumer<String> over) {
        this.plugin = plugin;
        this.settings = settings;
        this.worlds = worlds;
        this.settled = settled;
        this.on = on;
        this.over = over;
    }

    public Plugin plugin() {
        return plugin;
    }

    /** A number from the settings of the module {@code twists}. */
    public int number(String key) {
        return (int) settings.getInt("twists." + key);
    }

    /** The name of the overworld, which stands for this world as a whole. */
    String home() {
        return worlds.get(0);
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
        p.sendActionBar(line(p, text));
    }

    /** Big letters in the middle of the screen for a second. */
    void title(Player p, String text, String below) {
        p.showTitle(Title.title(line(p, text), line(p, below), Title.Times.times(Duration.ZERO, Duration.ofMillis(1100), Duration.ofMillis(300))));
        p.playSound(p.getLocation(), "minecraft:block.note_block.pling", 0.7f, 1f);
    }

    /** A sentence in the chat with something to click after it. */
    void button(Player p, String text, String label, String command) {
        if (Clickable.mustType(p)) Msg.info(p, text + " " + command);
        else p.sendMessage(line(p, "§7" + text).append(Component.text(" ")).append(line(p, "§a§l" + label).clickEvent(ClickEvent.runCommand(command)).hoverEvent(HoverEvent.showText(Component.text(command)))));
    }

    private static Component line(Player p, String text) {
        return LegacyComponentSerializer.legacySection().deserialize(Msg.tr(p, text));
    }

    /** The challenge is won, lost or can't go on: everything is as usual again until somebody starts it anew. */
    public void finish(String why) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (on.getAsBoolean()) over.accept(why);
        });
    }

    /** Hands something over; what does not fit falls to the ground. */
    public static void give(Player p, org.bukkit.inventory.ItemStack item) {
        for (org.bukkit.inventory.ItemStack rest : p.getInventory().addItem(item).values()) p.getWorld().dropItem(p.getLocation(), rest);
    }

    /** "diamond pickaxe". */
    static String name(org.bukkit.Material m) {
        return m.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
    }

    /** With so many things on the ground of one chunk nothing is added: more would make the server slow. */
    static boolean crowded(Location at) {
        int lying = 0;
        for (org.bukkit.entity.Entity one : at.getChunk().getEntities()) if (one instanceof org.bukkit.entity.Item) lying++;
        return lying > 300;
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
