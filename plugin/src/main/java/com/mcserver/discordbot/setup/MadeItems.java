package com.mcserver.discordbot.setup;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What {@code /setup} made on one Discord server: part key, Discord id and the name it was given. With this a later
 * run can change the look of its own channels instead of making a second set. An item an admin renamed by hand no
 * longer has the remembered name, and is then left alone.
 */
public record MadeItems(Map<String, Made> items) {

    public record Made(String id, String name) { }

    public static final MadeItems NONE = new MadeItems(Map.of());

    public MadeItems {
        items = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(items));
    }

    /** These items, with the ones of the last build added or replaced. */
    public MadeItems with(Map<String, Made> built) {
        Map<String, Made> all = new LinkedHashMap<>(items);
        all.putAll(built);
        return new MadeItems(all);
    }

    public String encode() {
        StringBuilder out = new StringBuilder();
        items.forEach((key, made) -> out.append(key).append('=').append(made.id()).append('|').append(made.name()).append('\n'));
        return out.toString();
    }

    public static MadeItems decode(String text) {
        if (text == null || text.isBlank()) return NONE;
        Map<String, Made> items = new LinkedHashMap<>();
        for (String line : text.split("\n")) {
            int eq = line.indexOf('=');
            int bar = line.indexOf('|', eq + 1);
            if (eq > 0 && bar > eq) items.put(line.substring(0, eq), new Made(line.substring(eq + 1, bar), line.substring(bar + 1)));
        }
        return new MadeItems(items);
    }
}
