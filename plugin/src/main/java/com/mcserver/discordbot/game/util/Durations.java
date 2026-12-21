package com.mcserver.discordbot.game.util;

import java.util.Locale;
import java.util.OptionalLong;

/** Parsing and printing of "30m", "24h", "7d" style durations. */
public final class Durations {

    private Durations() { }

    /** Seconds for "45s", "30m", "24h", "7d", "1w" or a plain number of seconds; empty if it is not one of those. */
    public static OptionalLong parseSeconds(String raw) {
        if (raw == null) return OptionalLong.empty();
        String text = raw.trim().toLowerCase(Locale.ROOT);
        if (!text.matches("\\d{1,9}[smhdw]?")) return OptionalLong.empty();
        char unit = text.charAt(text.length() - 1);
        long factor = 1;
        if (Character.isLetter(unit)) {
            text = text.substring(0, text.length() - 1);
            factor = switch (unit) {
                case 'm' -> 60L;
                case 'h' -> 3_600L;
                case 'd' -> 86_400L;
                case 'w' -> 604_800L;
                default -> 1L;
            };
        }
        return OptionalLong.of(Long.parseLong(text) * factor);
    }

    /** "3d 4h 5m", "45s", "0s". At most three units, so chat lines stay short. */
    public static String format(long totalSeconds) {
        long seconds = Math.max(0, totalSeconds);
        long days = seconds / 86_400;
        long hours = (seconds % 86_400) / 3_600;
        long minutes = (seconds % 3_600) / 60;
        long secs = seconds % 60;
        StringBuilder out = new StringBuilder();
        int units = 0;
        if (days > 0 && units < 3) { out.append(days).append("d "); units++; }
        if (hours > 0 && units < 3) { out.append(hours).append("h "); units++; }
        if (minutes > 0 && units < 3) { out.append(minutes).append("m "); units++; }
        if ((secs > 0 && units < 3) || units == 0) out.append(secs).append("s");
        return out.toString().trim();
    }
}
