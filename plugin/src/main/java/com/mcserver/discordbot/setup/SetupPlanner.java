package com.mcserver.discordbot.setup;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Works out what a theme would add to a server, without touching Discord. The wizard shows this as the
 * preview, and {@link ServerBuilder} follows the same rules when it builds, so what you see is what you get.
 *
 * Nothing is ever deleted or moved. What already exists is reused; it is renamed only when Cubora made it earlier
 * or an admin asked for it ({@link ServerMatch} decides).
 */
public final class SetupPlanner {

    private SetupPlanner() { }

    /** Something the server already has. @param restyle true if it gets the theme's name: it is ours, or an admin asked for it */
    public record Match(String id, String currentName, boolean restyle) { }

    /** What the server already has. */
    public interface Existing {
        /** The thing that already is this part, or null when it has to be made. */
        Match find(Type type, String key, String name);
    }

    public enum Type { ROLE, CATEGORY, TEXT, VOICE }

    /**
     * @param exists  true if nothing new is made for it
     * @param match   what it is on the server now; null for a new item and for a repeat of a name in this plan
     */
    public record Item(Type type, String key, String name, boolean exists, String parentKey, Match match) {
        /** It is there already and only its look changes. */
        public boolean restyled() { return match != null && match.restyle(); }

        /** The name after the build: a thing that is not restyled keeps its own. */
        public String shownName() { return match == null || match.restyle() ? name : match.currentName(); }
    }

    public record Plan(Theme theme, Set<String> features, List<Item> items, Map<String, String> bindings) {
        public long toCreate() { return items.stream().filter(i -> !i.exists()).count(); }

        public long reused() { return items.stream().filter(i -> i.exists() && !i.restyled()).count(); }

        public long restyled() { return items.stream().filter(Item::restyled).count(); }

        public Item item(String key) { return items.stream().filter(i -> i.key().equals(key)).findFirst().orElse(null); }

        public boolean has(String key) { return items.stream().anyMatch(i -> i.key().equals(key)); }
    }

    public static boolean featureOn(String feature, Set<String> enabled) {
        return feature == null || feature.isEmpty() || enabled.contains(feature);
    }

    public static Plan plan(Theme theme, Set<String> enabledFeatures, Existing existing) {
        List<Item> items = new ArrayList<>();
        // ServerBuilder matches by name, so a second item with a name this plan already creates is reused, not made again.
        Set<String> planned = new java.util.HashSet<>();
        for (Theme.RoleDef role : theme.roles()) {
            items.add(item(Type.ROLE, role.key(), role.name(), null, planned, existing));
        }
        for (Theme.CategoryDef category : theme.categories()) {
            if (!featureOn(category.feature(), enabledFeatures)) continue;
            List<Theme.ChannelDef> channels = category.channels().stream()
                    .filter(c -> featureOn(c.feature(), enabledFeatures)).toList();
            if (channels.isEmpty() && !category.channels().isEmpty()) continue;
            items.add(item(Type.CATEGORY, category.key(), category.name(), null, planned, existing));
            for (Theme.ChannelDef channel : channels) {
                items.add(item(channel.kind() == Theme.Kind.VOICE ? Type.VOICE : Type.TEXT, channel.key(), channel.name(),
                        category.key(), planned, existing));
            }
        }
        Map<String, String> bindings = new LinkedHashMap<>();
        for (Map.Entry<String, String> binding : theme.bindings().entrySet()) {
            boolean present = items.stream().anyMatch(i -> i.key().equals(binding.getValue()));
            if (present) bindings.put(binding.getKey(), binding.getValue());
        }
        return new Plan(theme, Set.copyOf(enabledFeatures), List.copyOf(items), Map.copyOf(bindings));
    }

    private static Item item(Type type, String key, String name, String parentKey, Set<String> planned, Existing existing) {
        boolean repeat = !planned.add(type + " " + name.toLowerCase(java.util.Locale.ROOT));
        Match match = repeat ? null : existing.find(type, key, name);
        return new Item(type, key, name, repeat || match != null, parentKey, match);
    }

    /**
     * The server as it will look: each category with its channels, then the roles. On a server that has some of it,
     * ➕ marks what is new, ✏️ what gets a new name and ♻️ what stays as it is. It is cut at a line, never in one.
     */
    public static String preview(Plan plan, int maxChars) {
        boolean marks = plan.reused() + plan.restyled() > 0;
        List<String> lines = new ArrayList<>();
        for (Item category : plan.items()) {
            if (category.type() != Type.CATEGORY) continue;
            lines.add("**" + category.shownName() + "**" + (marks ? " " + mark(category) : ""));
            for (Item child : plan.items()) {
                if (!category.key().equals(child.parentKey())) continue;
                lines.add("> " + (marks ? mark(child) + " " : "") + (child.type() == Type.VOICE ? "🔊 " : "# ") + child.shownName()
                        + (child.restyled() ? "  (now " + child.match().currentName() + ")" : ""));
            }
        }
        List<String> roles = new ArrayList<>();
        for (Item item : plan.items()) if (item.type() == Type.ROLE) roles.add((marks ? mark(item) + " " : "") + item.shownName());
        if (!roles.isEmpty()) lines.add("\n**Roles:** " + String.join(", ", roles));

        String all = String.join("\n", lines);
        if (all.length() <= maxChars) return all;
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            String more = "…and " + (lines.size() - i) + " more lines";
            if (out.length() + lines.get(i).length() + 1 + more.length() > maxChars) return out + more;
            out.append(lines.get(i)).append('\n');
        }
        return out.toString();
    }

    private static String mark(Item item) {
        return item.restyled() ? "✏️" : item.exists() ? "♻️" : "➕";
    }
}
