package com.mcserver.discordbot.guild.events;

import com.mcserver.discordbot.guild.giveaway.GiveawayRules;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;

/**
 * Reads when an event starts, in the server's time zone: {@code 2026-12-25 18:00}, {@code 25.12.2026 18:00},
 * {@code 18:00} (today, or tomorrow if that time has passed) or a delay like {@code in 2h} / {@code 1d}. Pure.
 */
public final class EventTime {

    public static final String ZONE = "events.timezone";

    private static final DateTimeFormatter[] DATE_TIMES = {
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
            DateTimeFormatter.ofPattern("d.M.yyyy HH:mm"),
            DateTimeFormatter.ofPattern("d/M/yyyy HH:mm")
    };

    private EventTime() { }

    /** The zone for a stored id, UTC when it is missing or unknown. */
    public static ZoneId zone(String raw) {
        if (raw == null || raw.isBlank()) return ZoneId.of("UTC");
        try {
            return ZoneId.of(raw.trim());
        } catch (DateTimeException e) {
            return ZoneId.of("UTC");
        }
    }

    public static boolean validZone(String raw) {
        try {
            ZoneId.of(raw.trim());
            return true;
        } catch (DateTimeException | NullPointerException e) {
            return false;
        }
    }

    /** Epoch seconds, or -1 when the text can't be read. */
    public static long parse(String raw, ZoneId zone, long nowEpoch) {
        if (raw == null) return -1;
        String text = raw.trim().toLowerCase(Locale.ROOT);
        if (text.startsWith("in ")) text = text.substring(3).trim();
        if (text.matches("[0-9smhdw ]+") && text.matches(".*[smhdw].*")) {
            long delay = GiveawayRules.parseDuration(text);
            return delay < 0 ? -1 : nowEpoch + delay;
        }
        for (DateTimeFormatter f : DATE_TIMES) {
            try {
                return LocalDateTime.parse(raw.trim(), f).atZone(zone).toEpochSecond();
            } catch (DateTimeParseException ignored) {
                // try the next format
            }
        }
        try {
            LocalTime time = LocalTime.parse(raw.trim(), DateTimeFormatter.ofPattern("H:mm"));
            LocalDate today = java.time.Instant.ofEpochSecond(nowEpoch).atZone(zone).toLocalDate();
            long at = today.atTime(time).atZone(zone).toEpochSecond();
            return at > nowEpoch ? at : today.plusDays(1).atTime(time).atZone(zone).toEpochSecond();
        } catch (DateTimeParseException e) {
            return -1;
        }
    }

    /** Why the start is refused, or null. */
    public static String problem(long startsAt, long now) {
        if (startsAt < 0) return "I can't read that time. Use 2026-12-25 18:00, 18:00 or in 2h.";
        if (startsAt <= now) return "That time has already passed.";
        if (startsAt > now + 366L * 86400) return "Events can be planned at most a year ahead.";
        return null;
    }
}
