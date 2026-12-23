package com.mcserver.discordbot.setup;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * A server owner's own layout: a base theme with some roles, categories or channels left out and others
 * renamed. Pure data. {@link #apply} returns an ordinary {@link Theme}, so {@link SetupPlanner} and
 * {@link ServerBuilder} need no special case. Permissions, access levels and features always come from
 * the base theme, so a custom theme can never grant more than the theme it started from.
 *
 * @param baseId  id of the theme it starts from
 * @param removed keys to leave out; removing a category removes its channels
 * @param renames key to new name; a rename of a removed item is kept but has no effect
 */
public record CustomTheme(String baseId, Set<String> removed, Map<String, String> renames) {

    public static final String ID = "custom";

    private static final Pattern KEY = Pattern.compile("[a-z0-9-]{1,32}");
    private static final Set<String> RESERVED_ROLE_NAMES = Set.of("everyone", "@everyone", "here", "@here");

    public CustomTheme {
        requireKey(baseId);
        if (baseId.equals(ID)) throw new IllegalArgumentException("a custom theme cannot be based on itself");
        removed.forEach(CustomTheme::requireKey);
        Map<String, String> clean = new TreeMap<>();
        renames.forEach((key, name) -> {
            requireKey(key);
            String trimmed = name.trim();
            if (trimmed.isEmpty()) throw new IllegalArgumentException("the new name for " + key + " is empty");
            if (trimmed.length() > 100) throw new IllegalArgumentException("the new name for " + key + " is over 100 characters");
            if (trimmed.chars().anyMatch(Character::isISOControl)) {
                throw new IllegalArgumentException("the new name for " + key + " has a line break or control character");
            }
            clean.put(key, trimmed);
        });
        removed = java.util.Collections.unmodifiableSet(new TreeSet<>(removed));
        renames = java.util.Collections.unmodifiableMap(clean);
    }

    /** @throws IllegalArgumentException with a plain-language reason when the result would not be usable */
    public Theme apply(Theme base) {
        if (!base.id().equals(baseId)) throw new IllegalArgumentException("this layout is based on " + baseId + ", not " + base.id());
        requireKnownKeys(base);

        List<Theme.RoleDef> roles = new ArrayList<>();
        Set<String> roleNames = new HashSet<>();
        for (Theme.RoleDef role : base.roles()) {
            if (removed.contains(role.key())) continue;
            String name = renames.getOrDefault(role.key(), role.name());
            if (RESERVED_ROLE_NAMES.contains(name.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("a role cannot be called " + name);
            }
            requireUnique(roleNames, name, "two roles are called " + name);
            roles.add(new Theme.RoleDef(role.key(), name, role.color(), role.hoist(), role.staff(), role.permissions()));
        }
        if (base.roles().stream().anyMatch(Theme.RoleDef::staff) && roles.stream().noneMatch(Theme.RoleDef::staff)) {
            throw new IllegalArgumentException("keep at least one staff role");
        }

        List<Theme.CategoryDef> categories = new ArrayList<>();
        Set<String> categoryNames = new HashSet<>();
        // The builder matches channels by name anywhere in the server, so one name twice in a theme would be built once.
        Map<String, String> channelHome = new LinkedHashMap<>();
        for (Theme.CategoryDef category : base.categories()) {
            if (removed.contains(category.key())) continue;
            String categoryName = renames.getOrDefault(category.key(), category.name());
            List<Theme.ChannelDef> channels = new ArrayList<>();
            for (Theme.ChannelDef channel : category.channels()) {
                if (removed.contains(channel.key())) continue;
                String rename = renames.get(channel.key());
                String name = rename == null ? channel.name() : Theme.channelName(rename, channel.kind());
                String home = channelHome.putIfAbsent(channel.kind() + " " + name.toLowerCase(Locale.ROOT), categoryName);
                if (home != null) {
                    throw new IllegalArgumentException("two channels are called " + name + " (in " + home + " and " + categoryName + ")");
                }
                channels.add(new Theme.ChannelDef(channel.key(), name, channel.kind(), channel.topic(), channel.access(), channel.feature()));
            }
            // A category emptied by removals goes too; one the theme shipped empty stays.
            if (channels.isEmpty() && !category.channels().isEmpty()) continue;
            requireUnique(categoryNames, categoryName, "two categories are called " + categoryName);
            categories.add(new Theme.CategoryDef(category.key(), categoryName, category.access(), category.feature(), List.copyOf(channels)));
        }
        if (roles.isEmpty() && categories.isEmpty()) throw new IllegalArgumentException("nothing is left to set up");

        Set<String> kept = new HashSet<>();
        roles.forEach(r -> kept.add(r.key()));
        categories.forEach(c -> {
            kept.add(c.key());
            c.channels().forEach(ch -> kept.add(ch.key()));
        });
        Map<String, String> bindings = new LinkedHashMap<>(base.bindings());
        bindings.values().removeIf(key -> !kept.contains(key));

        String title = "Custom (" + base.name() + ")";
        return new Theme(ID, title.length() <= 50 ? title : title.substring(0, 50),
                "Your own layout, based on the " + baseId + " theme.",
                List.copyOf(roles), List.copyOf(categories), Map.copyOf(bindings));
    }

    /** One setting per line: {@code base=}, {@code remove=} and {@code rename.<key>=}. */
    public String encode() {
        StringBuilder out = new StringBuilder("base=").append(baseId);
        if (!removed.isEmpty()) out.append("\nremove=").append(String.join(",", removed));
        renames.forEach((key, name) -> out.append("\nrename.").append(key).append('=').append(name));
        return out.toString();
    }

    /** @throws IllegalArgumentException if the stored text is damaged; nothing is guessed or dropped */
    public static CustomTheme decode(String text) {
        String base = null;
        Set<String> removed = new TreeSet<>();
        Map<String, String> renames = new TreeMap<>();
        Set<String> seen = new HashSet<>();
        for (String line : text.split("\n")) {
            int eq = line.indexOf('=');
            if (eq < 0) throw new IllegalArgumentException("bad custom theme line: " + line);
            String key = line.substring(0, eq);
            String value = line.substring(eq + 1);
            requireUnique(seen, key, "the custom theme repeats " + key);
            if (key.equals("base")) base = value;
            else if (key.equals("remove")) removed.addAll(List.of(value.split(",", -1)));
            else if (key.startsWith("rename.")) renames.put(key.substring("rename.".length()), value);
            else throw new IllegalArgumentException("unknown custom theme setting " + key);
        }
        if (base == null) throw new IllegalArgumentException("the custom theme has no base");
        return new CustomTheme(base, removed, renames);
    }

    private void requireKnownKeys(Theme base) {
        Set<String> known = new HashSet<>();
        base.roles().forEach(r -> known.add(r.key()));
        base.categories().forEach(c -> {
            known.add(c.key());
            c.channels().forEach(ch -> known.add(ch.key()));
        });
        Set<String> unknown = new TreeSet<>(removed);
        unknown.addAll(renames.keySet());
        unknown.removeAll(known);
        if (!unknown.isEmpty()) {
            throw new IllegalArgumentException("the " + base.id() + " theme has no " + String.join(", ", unknown));
        }
    }

    private static void requireUnique(Set<String> seen, String value, String message) {
        if (!seen.add(value.toLowerCase(Locale.ROOT))) throw new IllegalArgumentException(message);
    }

    private static void requireKey(String key) {
        if (key == null || !KEY.matcher(key).matches()) throw new IllegalArgumentException("bad theme key: " + key);
    }
}
