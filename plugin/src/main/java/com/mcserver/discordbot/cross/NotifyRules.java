package com.mcserver.discordbot.cross;

import java.util.List;

/** Pure rules for player notifications. */
public final class NotifyRules {

    private NotifyRules() { }

    /** The player's choice wins; without one the owner's default counts. A kind the owner switched off is never sent. */
    public static boolean wanted(Boolean choice, boolean defaultOn, boolean kindAllowed) {
        return kindAllowed && (choice == null ? defaultOn : choice);
    }

    /** True inside quiet hours. {@code from} 22 and {@code to} 7 means 22:00 to 06:59. */
    public static boolean quiet(Integer from, Integer to, int hour) {
        if (from == null || to == null || from.equals(to)) return false;
        return from < to ? hour >= from && hour < to : hour >= from || hour < to;
    }

    /** Several messages in one, so a busy hour is one ping. {@code total} may be more than what is listed. */
    public static String digest(List<String> bodies) {
        if (bodies.size() == 1) return "🔔 " + bodies.get(0);
        StringBuilder sb = new StringBuilder("🔔 While you were away:");
        for (String body : bodies) sb.append("\n• ").append(body);
        return sb.length() > 1900 ? sb.substring(0, 1899) + "…" : sb.toString();
    }
}
