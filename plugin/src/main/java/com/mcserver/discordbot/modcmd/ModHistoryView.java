package com.mcserver.discordbot.modcmd;

import java.util.List;

/**
 * Text of {@code /warnings} and {@code /modlogs}. An embed description holds 4096 characters and JDA throws
 * when it is longer, so 15 entries with a 1000 character reason each used to produce no reply at all.
 * Every field is clipped, so {@code ROWS * MAX_LINE} plus the header line stays far under the limit.
 */
public final class ModHistoryView {
    public static final int ROWS = 15;
    public static final int REASON_MAX = 150;
    public static final int MODERATOR_MAX = 40;
    /** Longest possible line (type 20, reason 150, moderator 40, day 20 plus the fixed words) times ROWS fits an embed. */
    public static final int MAX_LINE = 260;

    public record Entry(String type, String reason, String moderator, String date) { }

    private ModHistoryView() { }

    /** Converts the rows of {@code ModerationStore} (maps with type, reason, moderator, date). */
    public static List<Entry> entries(List<? extends java.util.Map<?, ?>> rows) {
        List<Entry> out = new java.util.ArrayList<>();
        for (java.util.Map<?, ?> r : rows) {
            out.add(new Entry(String.valueOf(r.get("type")), String.valueOf(r.get("reason")),
                    String.valueOf(r.get("moderator")), String.valueOf(r.get("date"))));
        }
        return out;
    }

    /** @param withType the modlogs form shows {@code [TYPE]}, the warnings form shows a number. */
    public static String lines(List<Entry> all, boolean withType) {
        int start = Math.max(0, all.size() - ROWS);
        String[] rows = new String[all.size() - start];
        for (int i = start; i < all.size(); i++) {
            Entry e = all.get(i);
            String head = withType ? "**[" + clip(e.type(), 20) + "]** " : "**" + (i + 1) + ".** ";
            rows[i - start] = head + clip(e.reason(), REASON_MAX) + " \u2014 by " + clip(e.moderator(), MODERATOR_MAX)
                    + " (" + day(e.date()) + ")\n";
        }
        int hidden = start;
        StringBuilder sb = new StringBuilder();
        if (hidden > 0) {
            sb.append("*\u2026").append(hidden).append(" earlier entr").append(hidden == 1 ? "y" : "ies").append(" hidden*\n");
        }
        for (String row : rows) sb.append(row);
        return sb.toString();
    }

    static String clip(String text, int max) {
        String t = text == null ? "" : text.replaceAll("\\s+", " ").trim();
        if (t.isEmpty()) t = "-";
        return t.length() <= max ? t : t.substring(0, max - 1) + "\u2026";
    }

    /** The stored date is an ISO instant; the day is enough in a list. */
    static String day(String iso) {
        if (iso != null && iso.length() >= 10 && iso.matches("\\d{4}-\\d{2}-\\d{2}.*")) return iso.substring(0, 10);
        return clip(iso, 20);
    }
}
