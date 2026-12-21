package com.mcserver.discordbot.community;

import java.util.Set;

/** Pure decision for the autorole: which role (if any) a new member gets. */
public final class AutoRoleRules {

    private AutoRoleRules() { }

    /**
     * @return the role id to give, or "" for none (autorole off, nobody configured, or the member is excluded)
     */
    public static String pick(CommunitySettings.AutoRole config, String userId, boolean isBot) {
        if (!config.enabled()) return "";
        if (config.excludedUserIds().contains(userId)) return "";
        String role = isBot ? config.botRoleId() : config.memberRoleId();
        return role == null ? "" : role;
    }

    /** Parses the stored comma separated id list. Blank and duplicate entries are dropped. */
    public static Set<String> parseIds(String stored) {
        java.util.LinkedHashSet<String> ids = new java.util.LinkedHashSet<>();
        if (stored == null) return ids;
        for (String part : stored.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) ids.add(trimmed);
        }
        return ids;
    }

    public static String joinIds(Set<String> ids) {
        return String.join(",", ids);
    }
}
