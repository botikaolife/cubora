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
 * Additive only: anything that already exists (matched by name, ignoring case) is reused, never renamed,
 * moved or deleted.
 */
public final class SetupPlanner {

    private SetupPlanner() { }

    /** What the server already has. */
    public interface Existing {
        boolean role(String name);

        boolean category(String name);

        /** A channel of this kind with this name, in the category with that name (or anywhere when the category is new). */
        boolean channel(Theme.Kind kind, String name, String categoryName);
    }

    public enum Type { ROLE, CATEGORY, TEXT, VOICE }

    public record Item(Type type, String key, String name, boolean exists, String parentKey) { }

    public record Plan(Theme theme, Set<String> features, List<Item> items, Map<String, String> bindings) {
        public long toCreate() { return items.stream().filter(i -> !i.exists()).count(); }

        public long reused() { return items.stream().filter(Item::exists).count(); }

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
            boolean repeat = !planned.add("role " + role.name().toLowerCase(java.util.Locale.ROOT));
            items.add(new Item(Type.ROLE, role.key(), role.name(), repeat || existing.role(role.name()), null));
        }
        for (Theme.CategoryDef category : theme.categories()) {
            if (!featureOn(category.feature(), enabledFeatures)) continue;
            List<Theme.ChannelDef> channels = category.channels().stream()
                    .filter(c -> featureOn(c.feature(), enabledFeatures)).toList();
            if (channels.isEmpty() && !category.channels().isEmpty()) continue;
            boolean categoryRepeat = !planned.add("category " + category.name().toLowerCase(java.util.Locale.ROOT));
            items.add(new Item(Type.CATEGORY, category.key(), category.name(), categoryRepeat || existing.category(category.name()), null));
            for (Theme.ChannelDef channel : channels) {
                boolean channelRepeat = !planned.add(channel.kind() + " " + channel.name().toLowerCase(java.util.Locale.ROOT));
                boolean exists = channelRepeat || existing.channel(channel.kind(), channel.name(), category.name());
                items.add(new Item(channel.kind() == Theme.Kind.VOICE ? Type.VOICE : Type.TEXT,
                        channel.key(), channel.name(), exists, category.key()));
            }
        }
        Map<String, String> bindings = new LinkedHashMap<>();
        for (Map.Entry<String, String> binding : theme.bindings().entrySet()) {
            boolean present = items.stream().anyMatch(i -> i.key().equals(binding.getValue()));
            if (present) bindings.put(binding.getKey(), binding.getValue());
        }
        return new Plan(theme, Set.copyOf(enabledFeatures), List.copyOf(items), Map.copyOf(bindings));
    }

    /** The preview text: roles, then each category with its channels. New items are marked ➕, reused ones ♻️. */
    public static String preview(Plan plan, int maxChars) {
        StringBuilder out = new StringBuilder();
        out.append("**Roles**\n");
        for (Item item : plan.items()) {
            if (item.type() == Type.ROLE) out.append(mark(item)).append(item.name()).append('\n');
        }
        for (Item category : plan.items()) {
            if (category.type() != Type.CATEGORY) continue;
            out.append("\n**").append(category.name()).append("**").append(category.exists() ? " ♻️" : " ➕").append('\n');
            for (Item child : plan.items()) {
                if (!category.key().equals(child.parentKey())) continue;
                out.append(mark(child)).append(child.type() == Type.VOICE ? "🔊 " : "# ").append(child.name()).append('\n');
            }
        }
        String text = out.toString();
        return text.length() <= maxChars ? text : text.substring(0, maxChars - 1) + "…";
    }

    private static String mark(Item item) {
        return item.exists() ? "♻️ " : "➕ ";
    }
}
