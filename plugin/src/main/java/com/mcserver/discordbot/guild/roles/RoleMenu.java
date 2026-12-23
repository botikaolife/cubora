package com.mcserver.discordbot.guild.roles;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A role menu: a title, its roles with button labels, and whether a member may hold only one of them.
 * Pure model; the roles are kept as {@code id=label;id=label}.
 */
public record RoleMenu(long id, String guildId, String title, boolean exclusive, Map<String, String> roles,
                       String channelId, String messageId) {

    /** Discord allows 25 buttons in a message and 25 options in a select menu. */
    public static final int MAX_ROLES = 25;
    public static final int MAX_LABEL = 80;

    public static Map<String, String> parseRoles(String raw) {
        Map<String, String> out = new LinkedHashMap<>();
        if (raw == null || raw.isBlank()) return out;
        for (String part : raw.split(";")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            out.put(part.substring(0, eq), part.substring(eq + 1));
        }
        return out;
    }

    public static String formatRoles(Map<String, String> roles) {
        List<String> parts = new ArrayList<>();
        roles.forEach((id, label) -> parts.add(id + "=" + cleanLabel(label)));
        return String.join(";", parts);
    }

    /** A label safe to store: no separators, at most {@link #MAX_LABEL} characters, never blank. */
    public static String cleanLabel(String label) {
        String clean = label == null ? "" : label.replace(';', ',').replace('=', '-').replace('\n', ' ').trim();
        if (clean.length() > MAX_LABEL) clean = clean.substring(0, MAX_LABEL);
        return clean.isEmpty() ? "Role" : clean;
    }

    /**
     * The roles to remove when a member picks {@code chosen}: in a single-choice menu, every other menu role they hold.
     */
    public List<String> toRemoveWhenPicking(String chosen, List<String> memberRoleIds) {
        List<String> out = new ArrayList<>();
        if (!exclusive) return out;
        for (String id : roles.keySet()) {
            if (!id.equals(chosen) && memberRoleIds.contains(id)) out.add(id);
        }
        return out;
    }
}
