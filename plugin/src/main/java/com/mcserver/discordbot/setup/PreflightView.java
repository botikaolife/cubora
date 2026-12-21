package com.mcserver.discordbot.setup;

import java.util.List;

/**
 * Text for the preflight part of the {@code /setup} preview. Pure, so the size rules are tested without JDA.
 * A Discord embed field value holds at most 1024 characters and a whole embed 6000, so each field is cut by whole
 * lines and says how many it left out.
 */
public final class PreflightView {

    /** Room kept for one field; Discord allows 1024. */
    public static final int FIELD_MAX = 900;

    private PreflightView() { }

    /** One bullet per item, cut after the last whole line that fits {@code max}; "None" for an empty list. */
    public static String bullets(String icon, List<String> items, int max) {
        if (items.isEmpty()) return "None";
        StringBuilder out = new StringBuilder();
        int shown = 0;
        for (String item : items) {
            String line = icon + " " + cut(item, 300) + "\n";
            String more = "…and " + (items.size() - shown - 1) + " more";
            boolean last = shown == items.size() - 1;
            // Keep room for the "and N more" line unless this is the last item and it fits whole.
            if (out.length() + line.length() + (last ? 0 : more.length()) > max) break;
            out.append(line);
            shown++;
        }
        if (shown < items.size()) {
            if (shown == 0) return cut(items.get(0), max - 20) + "\n…and " + (items.size() - 1) + " more";
            out.append("…and ").append(items.size() - shown).append(" more");
        }
        return out.toString().stripTrailing();
    }

    private static String cut(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
