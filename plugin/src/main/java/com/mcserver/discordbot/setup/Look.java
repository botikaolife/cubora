package com.mcserver.discordbot.setup;

import net.dv8tion.jda.api.utils.data.DataObject;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/**
 * How a server built by {@code /setup} looks: the pattern of its channel names, its emojis, colours and wording.
 * One JSON file in {@code themes/} is one look. It never says which channels exist (the answers do) and never
 * touches permissions, so a look sent in by anybody is safe to ship.
 *
 * @param text     pattern for text channels, e.g. <code>{emoji}」{name}</code>
 * @param names    part key to its own wording, for the parts that should not have the usual name
 * @param colors   role key to colour
 * @param welcome  the welcome message, with the placeholders of {@code /welcome}
 */
public record Look(String id, String name, String emoji, String description, int color,
                   String text, String voice, String category, String role, boolean upperCategories,
                   Map<String, String> emojis, Map<String, String> names, Map<String, Integer> colors, String welcome) {

    private static final Pattern ID = Pattern.compile("[a-z0-9-]{1,32}");
    private static final Set<String> SETTINGS = Set.of("id", "name", "emoji", "description", "color", "text", "voice",
            "category", "role", "upper-categories", "emojis", "names", "colors", "welcome");
    /** Discord drops these from text channel names, so a pattern with them would never match what was made. */
    private static final Pattern DROPPED = Pattern.compile("[!-,./:-@\\[-^`{-~]");

    /** @throws IllegalArgumentException with a plain-language reason when the file cannot be used */
    public static Look parse(String json) {
        DataObject root = DataObject.fromJson(json);
        for (String key : root.keys()) {
            if (!SETTINGS.contains(key)) throw new IllegalArgumentException("unknown setting " + key);
        }
        String id = root.getString("id", "");
        if (!ID.matcher(id).matches()) throw new IllegalArgumentException("id must be 1-32 characters: a-z, 0-9, -");
        if (id.equals(CustomTheme.ID)) throw new IllegalArgumentException("the id " + CustomTheme.ID + " is reserved");
        String description = required(root, "description", 100);
        String text = pattern(root, "text", "{emoji}」{name}");
        if (DROPPED.matcher(text.replace("{emoji}", "").replace("{name}", "")).find()) {
            throw new IllegalArgumentException("text: Discord removes ! . : | [ ] and similar signs from channel names, use ones like 」 ・ ┃");
        }
        Set<String> parts = Blueprint.keys();
        Map<String, String> emojis = texts(root, "emojis", parts, 16);
        Map<String, String> names = texts(root, "names", parts, 60);
        Map<String, Integer> colors = new LinkedHashMap<>();
        texts(root, "colors", Blueprint.roleKeys(), 7).forEach((key, hex) -> colors.put(key, ThemeLoader.color(hex)));
        String welcome = root.getString("welcome", "");
        if (welcome.length() > 500) throw new IllegalArgumentException("welcome is over 500 characters");
        return new Look(id, required(root, "name", 50), required(root, "emoji", 16), description,
                ThemeLoader.color(required(root, "color", 7)), text, pattern(root, "voice", "{emoji} {name}"),
                pattern(root, "category", "{emoji} {name}"), pattern(root, "role", "{name}"),
                root.getBoolean("upper-categories", false), Map.copyOf(emojis), Map.copyOf(names), Map.copyOf(colors), welcome);
    }

    String text(String key, String defaultEmoji, String defaultName) {
        return fill(text, key, defaultEmoji, defaultName, UnaryOperator.identity());
    }

    String voice(String key, String defaultEmoji, String defaultName) {
        return fill(voice, key, defaultEmoji, defaultName, UnaryOperator.identity());
    }

    String category(String key, String defaultEmoji, String defaultName) {
        return fill(category, key, defaultEmoji, defaultName, upperCategories ? s -> s.toUpperCase(Locale.ROOT) : UnaryOperator.identity());
    }

    String role(String key, String defaultEmoji, String defaultName) {
        return fill(role, key, defaultEmoji, defaultName, UnaryOperator.identity());
    }

    int roleColor(String key, String defaultHex) {
        Integer own = colors.get(key);
        return own == null ? ThemeLoader.color(defaultHex) : own;
    }

    private String fill(String pattern, String key, String defaultEmoji, String defaultName, UnaryOperator<String> letters) {
        return pattern.replace("{emoji}", emojis.getOrDefault(key, defaultEmoji))
                .replace("{name}", letters.apply(names.getOrDefault(key, defaultName)));
    }

    private static String pattern(DataObject root, String key, String fallback) {
        String value = root.getString(key, fallback);
        if (!value.contains("{name}")) throw new IllegalArgumentException(key + " needs {name} in it");
        if (value.length() > 40) throw new IllegalArgumentException(key + " is over 40 characters");
        return value;
    }

    private static String required(DataObject root, String key, int max) {
        String value = root.getString(key, "").trim();
        if (value.isEmpty()) throw new IllegalArgumentException(key + " is missing");
        if (value.length() > max) throw new IllegalArgumentException(key + " is over " + max + " characters");
        return value;
    }

    private static Map<String, String> texts(DataObject root, String section, Set<String> allowed, int max) {
        Map<String, String> out = new LinkedHashMap<>();
        if (!root.hasKey(section)) return out;
        DataObject values = root.getObject(section);
        for (String key : values.keys()) {
            if (!allowed.contains(key)) {
                throw new IllegalArgumentException(section + ": there is no part called " + key + ". Use one of " + String.join(", ", List.copyOf(allowed)));
            }
            String value = values.getString(key).trim();
            if (value.isEmpty() || value.length() > max) throw new IllegalArgumentException(section + "." + key + " must be 1 to " + max + " characters");
            out.put(key, value);
        }
        return out;
    }
}
