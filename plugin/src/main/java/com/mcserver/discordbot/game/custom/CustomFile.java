package com.mcserver.discordbot.game.custom;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Named entries in one YAML file that both people and commands change. The file is the only copy: a change from the game
 * reads it again, checks the changed entry, and only then writes it, so edits made by hand are kept and a wrong value is
 * never saved. An entry that cannot be read is left out and listed in {@link #problems}; a file that cannot be read at
 * all changes nothing. Main thread.
 */
public final class CustomFile<T> {

    private static final Pattern ID = Pattern.compile("[a-z0-9][a-z0-9_-]{0,31}");
    public static final int MAX_ENTRIES = 500;

    private final File file;
    private final String root;
    private final BiFunction<String, ConfigurationSection, T> parser;
    private final Consumer<String> warn;
    private Map<String, T> entries = Map.of();
    private Map<String, String> problems = Map.of();

    public CustomFile(File file, String root, BiFunction<String, ConfigurationSection, T> parser, Consumer<String> warn) {
        this.file = file;
        this.root = root;
        this.parser = parser;
        this.warn = warn;
    }

    public static boolean isId(String text) {
        return ID.matcher(text).matches();
    }

    public Map<String, T> all() {
        return entries;
    }

    public T get(String id) {
        return entries.get(id);
    }

    /** Entries that were left out, and why. */
    public Map<String, String> problems() {
        return problems;
    }

    private YamlConfiguration read() {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            if (file.exists()) yaml.load(file);
        } catch (IOException | InvalidConfigurationException e) {
            throw new IllegalArgumentException(file.getName() + " could not be read, so nothing was changed: " + String.valueOf(e.getMessage()).lines().findFirst().orElse(""));
        }
        return yaml;
    }

    /** False when the file cannot be read; what was loaded before stays in use. */
    public boolean reload() {
        try {
            load(read());
            return true;
        } catch (IllegalArgumentException e) {
            warn.accept(e.getMessage());
            return false;
        }
    }

    private void load(YamlConfiguration yaml) {
        Map<String, T> good = new LinkedHashMap<>();
        Map<String, String> bad = new LinkedHashMap<>();
        ConfigurationSection all = yaml.getConfigurationSection(root);
        if (all != null) {
            for (String id : all.getKeys(false)) {
                try {
                    if (!isId(id)) throw new IllegalArgumentException("a name can only have small letters, numbers, - and _");
                    if (good.size() >= MAX_ENTRIES) throw new IllegalArgumentException("there are more than " + MAX_ENTRIES);
                    ConfigurationSection s = all.getConfigurationSection(id);
                    if (s == null) throw new IllegalArgumentException("it is empty");
                    good.put(id, parser.apply(id, s));
                } catch (IllegalArgumentException e) {
                    bad.put(id, e.getMessage());
                    warn.accept(file.getName() + ": " + id + " was left out: " + e.getMessage());
                }
            }
        }
        entries = java.util.Collections.unmodifiableMap(good);
        problems = java.util.Collections.unmodifiableMap(bad);
    }

    /**
     * Changes one entry, or makes it when {@code create} is set.
     *
     * @param check sees the entry before (null when new or unreadable) and after; throws to refuse the change
     * @throws IllegalArgumentException with the reason, in words for the person who asked; nothing is written then
     */
    public T edit(String id, boolean create, Consumer<ConfigurationSection> change, Check<T> check) {
        if (!isId(id)) throw new IllegalArgumentException("a name can only have small letters, numbers, - and _ (at most 32)");
        YamlConfiguration yaml = read();
        ConfigurationSection all = yaml.getConfigurationSection(root);
        if (all == null) all = yaml.createSection(root);
        ConfigurationSection s = all.getConfigurationSection(id);
        if (create && s != null) throw new IllegalArgumentException("there is already one called " + id);
        if (!create && s == null) throw new IllegalArgumentException("there is none called " + id);
        if (create && all.getKeys(false).size() >= MAX_ENTRIES) throw new IllegalArgumentException("there are already " + MAX_ENTRIES);
        T before = create ? null : parsed(id, s);
        if (s == null) s = all.createSection(id);
        change.accept(s);
        T after = parser.apply(id, s);
        check.check(before, after);
        write(yaml);
        load(yaml);
        return after;
    }

    public interface Check<T> {
        void check(T before, T after);
    }

    private T parsed(String id, ConfigurationSection s) {
        try {
            return parser.apply(id, s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public void delete(String id) {
        YamlConfiguration yaml = read();
        ConfigurationSection all = yaml.getConfigurationSection(root);
        if (all == null || !all.contains(id)) throw new IllegalArgumentException("there is none called " + id);
        all.set(id, null);
        write(yaml);
        load(yaml);
    }

    /** A copy of an entry's values, to make another one from; null when there is none. */
    public Map<String, Object> values(String id) {
        ConfigurationSection s = read().getConfigurationSection(root + "." + id);
        return s == null ? null : s.getValues(true);
    }

    /** Fills a new entry with {@link #values}. */
    public static void fill(ConfigurationSection to, Map<String, Object> values) {
        values.forEach((k, v) -> {
            if (!(v instanceof ConfigurationSection)) to.set(k, v);
        });
    }

    private void write(YamlConfiguration yaml) {
        Path target = file.toPath();
        Path temp = target.resolveSibling(file.getName() + ".tmp");
        try {
            Files.createDirectories(target.toAbsolutePath().getParent());
            Files.writeString(temp, yaml.saveToString(), StandardCharsets.UTF_8);
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new IllegalArgumentException(file.getName() + " could not be written: " + e.getMessage());
        }
    }
}
