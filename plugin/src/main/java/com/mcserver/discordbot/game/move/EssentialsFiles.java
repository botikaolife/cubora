package com.mcserver.discordbot.game.move;

import com.mcserver.discordbot.game.SavedLocation;
import com.mcserver.discordbot.game.util.Money;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

/** Reads what EssentialsX keeps in {@code plugins/Essentials}. Only reads; never changes a file there. Blocking. */
final class EssentialsFiles {

    /** @param worlds gives the name of a world for the id or name in the file, or null when there is no such world */
    static Incoming read(Path folder, UnaryOperator<String> worlds) throws IOException {
        Incoming in = new Incoming("EssentialsX");
        for (Path f : yaml(folder.resolve("userdata"))) {
            UUID id;
            try {
                id = UUID.fromString(stem(f));
            } catch (IllegalArgumentException e) {
                continue; // NPCs and very old files are named after the player
            }
            YamlConfiguration y = load(f, in);
            if (y == null) continue;
            ConfigurationSection homes = y.getConfigurationSection("homes");
            Map<String, SavedLocation> places = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            if (homes != null) for (String name : homes.getKeys(false)) place(homes.getConfigurationSection(name), name, places, worlds, in);
            Long cents = y.contains("money") ? cents(y.getString("money")) : null;
            if (y.contains("money") && cents == null) in.problem(f.getFileName() + ": its money \"" + y.getString("money") + "\" is not an amount Minecord can store");
            in.people.add(new Incoming.Person(id, y.getString("last-account-name", y.getString("lastAccountName", "")), cents, places));
        }
        for (Path f : yaml(folder.resolve("warps"))) {
            YamlConfiguration y = load(f, in);
            if (y != null) place(y, y.getString("name", stem(f)), in.warps, worlds, in);
        }
        return in;
    }

    private EssentialsFiles() { }

    private static List<Path> yaml(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.list(folder)) {
            return new ArrayList<>(files.filter(f -> f.getFileName().toString().endsWith(".yml") && Files.isRegularFile(f)).sorted().toList());
        }
    }

    private static String stem(Path f) {
        String name = f.getFileName().toString();
        return name.substring(0, name.length() - ".yml".length());
    }

    private static YamlConfiguration load(Path f, Incoming in) {
        YamlConfiguration y = new YamlConfiguration();
        try {
            y.loadFromString(Files.readString(f, StandardCharsets.UTF_8));
            return y;
        } catch (IOException | InvalidConfigurationException e) {
            in.problem(f.getFileName() + " could not be read");
            return null;
        }
    }

    private static void place(ConfigurationSection s, String name, Map<String, SavedLocation> to, UnaryOperator<String> worlds, Incoming in) {
        if (s == null) return;
        // Newer files keep the id under "world" and the name next to it.
        String world = worlds.apply(s.getString("world-name", ""));
        if (world == null) world = worlds.apply(s.getString("world", ""));
        String clean = Incoming.cleanName(name);
        if (world == null || clean.isEmpty()) {
            in.lostPlaces++;
            return;
        }
        // Two names can become the same one; the second gets a number.
        String free = clean;
        for (int i = 2; to.containsKey(free); i++) free = clean.substring(0, Math.min(clean.length(), 20)) + "_" + i;
        to.put(free, new SavedLocation(world, s.getDouble("x"), s.getDouble("y"), s.getDouble("z"), (float) s.getDouble("yaw"), (float) s.getDouble("pitch")));
    }

    /** Cents, rounded down so nobody gets more than they had; null when it is no amount Minecord can store. */
    static Long cents(String money) {
        try {
            BigDecimal c = new BigDecimal(money.strip()).movePointRight(2).setScale(0, RoundingMode.DOWN);
            return c.signum() < 0 ? Long.valueOf(0) : c.compareTo(BigDecimal.valueOf(Money.MAX_CENTS)) > 0 ? null : Long.valueOf(c.longValueExact());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
