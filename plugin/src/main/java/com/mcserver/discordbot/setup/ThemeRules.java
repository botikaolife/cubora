package com.mcserver.discordbot.setup;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Rules a theme must meet so that {@link SetupPlanner} (the preview) and {@link ServerBuilder} (the build) agree.
 * Pure: no Discord types, so {@link ThemeLoader} calls it and the tests need no JDA.
 */
public final class ThemeRules {

    private ThemeRules() { }

    /**
     * The builder matches by name, so two items with one name would be planned as two but built as one (the
     * second finds the first). Roles, categories, and channels of one kind (anywhere in the theme) must each be distinct.
     *
     * @throws IllegalArgumentException naming the clash
     */
    public static void requireDistinctNames(List<Theme.RoleDef> roles, List<Theme.CategoryDef> categories) {
        Set<String> seen = new HashSet<>();
        for (Theme.RoleDef role : roles) {
            if (!seen.add(role.name().toLowerCase(Locale.ROOT))) throw new IllegalArgumentException("two roles are called " + role.name());
        }
        seen.clear();
        for (Theme.CategoryDef category : categories) {
            if (!seen.add(category.name().toLowerCase(Locale.ROOT))) throw new IllegalArgumentException("two categories are called " + category.name());
        }
        Map<String, String> where = new LinkedHashMap<>();
        for (Theme.CategoryDef category : categories) {
            for (Theme.ChannelDef channel : category.channels()) {
                String first = where.putIfAbsent(channel.kind() + " " + channel.name().toLowerCase(Locale.ROOT), category.name());
                if (first != null) {
                    throw new IllegalArgumentException("two " + (channel.kind() == Theme.Kind.VOICE ? "voice" : "text") + " channels are called "
                            + channel.name() + " (in " + first + " and " + category.name() + ")");
                }
            }
        }
    }

    /**
     * A channel is made inside its category and inherits the category's permission overwrites; the builder only adds
     * to them, never loosens them. So a channel may be as strict as its category or stricter, never more open.
     *
     * @throws IllegalArgumentException naming the channel and category
     */
    public static void requireChannelAccess(String channelKey, Theme.Access channel, String categoryKey, Theme.Access category) {
        if (channel.ordinal() < category.ordinal()) {
            throw new IllegalArgumentException("channel " + channelKey + " is more open than its category " + categoryKey
                    + ": a channel can only be as strict as its category or stricter");
        }
    }
}
