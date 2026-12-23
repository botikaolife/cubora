package com.mcserver.discordbot.game.custom;

import com.mcserver.discordbot.game.util.Durations;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalLong;

/** Strict reading and changing of values in the custom files: a wrong value is an error, never a silent default. */
final class Fields {

    private Fields() { }

    static List<String> lines(ConfigurationSection s, String key) {
        if (!s.contains(key)) return List.of();
        if (!s.isList(key)) return List.of(String.valueOf(s.get(key)));
        List<String> out = new ArrayList<>();
        for (Object o : s.getList(key)) {
            // "message Note: x" without quotes is read as a map by YAML.
            if (!(o instanceof String || o instanceof Number || o instanceof Boolean)) throw new IllegalArgumentException("put quotes around every line under \"" + key + "\"");
            out.add(String.valueOf(o));
        }
        return out;
    }

    static int number(ConfigurationSection s, String key, int def, int min, int max) {
        String raw = s.getString(key);
        if (raw == null) return def;
        if (!raw.strip().matches("\\d{1,9}") || Integer.parseInt(raw.strip()) < min || Integer.parseInt(raw.strip()) > max) {
            throw new IllegalArgumentException(key + " must be a number from " + min + " to " + max);
        }
        return Integer.parseInt(raw.strip());
    }

    static long duration(ConfigurationSection s, String key, long def) {
        String raw = s.getString(key);
        if (raw == null) return def;
        OptionalLong v = Durations.parseSeconds(raw);
        if (v.isEmpty()) throw new IllegalArgumentException(key + " must be a time like 30s, 5m, 2h or 1d");
        return v.getAsLong();
    }

    /**
     * Changes a list with the words a person typed: {@code add <line>}, {@code insert <n> <line>}, {@code remove <n>} or
     * {@code move <n> <to>}.
     */
    static void edit(ConfigurationSection s, String key, String[] words) {
        List<String> lines = new ArrayList<>(lines(s, key));
        String op = words.length == 0 ? "" : words[0].toLowerCase(java.util.Locale.ROOT);
        switch (op) {
            case "add" -> lines.add(rest(words, 1));
            case "insert" -> lines.add(position(words, 1, lines.size() + 1), rest(words, 2));
            case "remove" -> lines.remove(position(words, 1, lines.size()));
            case "move" -> {
                int from = position(words, 1, lines.size());
                int to = position(words, 2, lines.size());
                lines.add(to, lines.remove(from));
            }
            default -> throw new IllegalArgumentException("write add <line>, insert <number> <line>, remove <number> or move <number> <to>");
        }
        s.set(key, lines.isEmpty() ? null : lines);
    }

    private static String rest(String[] words, int from) {
        String text = words.length <= from ? "" : String.join(" ", Arrays.copyOfRange(words, from, words.length)).strip();
        if (text.isEmpty()) throw new IllegalArgumentException("write the line to add");
        return text;
    }

    private static int position(String[] words, int at, int size) {
        String w = words.length > at ? words[at] : "";
        if (!w.matches("\\d{1,3}") || Integer.parseInt(w) < 1 || Integer.parseInt(w) > size) {
            throw new IllegalArgumentException(size == 0 ? "there is nothing in it yet" : "write a number from 1 to " + size);
        }
        return Integer.parseInt(w) - 1;
    }
}
