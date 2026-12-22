package com.mcserver.discordbot.game.custom;

import com.mcserver.discordbot.game.util.Durations;

import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * When something repeats: {@code every 30m}, {@code daily 18:00}, {@code weekly mon,fri 18:00}, {@code monthly 1 18:00}
 * or {@code once 2026-12-24T18:00}. Clock times stay the same when the clocks change. Pure.
 */
public record Schedule(Kind kind, long seconds, LocalTime time, Set<DayOfWeek> days, int dayOfMonth, LocalDateTime at) {

    public enum Kind { EVERY, DAILY, WEEKLY, MONTHLY, ONCE }

    public static final long SHORTEST = 10;
    public static final String HELP = "every 30m, daily 18:00, weekly mon,fri 18:00, monthly 1 18:00 or once 2026-12-24T18:00";

    /** Null when the first word is not a schedule. Throws when it is one but the rest is wrong. */
    public static Schedule parse(String text) {
        String[] w = text.strip().split("\\s+");
        try {
            switch (w[0].toLowerCase(Locale.ROOT)) {
                case "every" -> {
                    long s = w.length == 2 && w[1].matches("\\d+[a-zA-Z]") ? Durations.parseSeconds(w[1]).orElse(0) : 0;
                    if (s < SHORTEST || s > 366L * 86_400) throw bad("write it as every 30m, every 2h or every 1d (at least " + SHORTEST + "s)");
                    return new Schedule(Kind.EVERY, s, null, Set.of(), 0, null);
                }
                case "daily" -> {
                    if (w.length != 2) throw bad("write it as daily 18:00");
                    return new Schedule(Kind.DAILY, 0, time(w[1]), Set.of(), 0, null);
                }
                case "weekly" -> {
                    if (w.length != 3) throw bad("write it as weekly mon,fri 18:00");
                    return new Schedule(Kind.WEEKLY, 0, time(w[2]), days(w[1]), 0, null);
                }
                case "monthly" -> {
                    if (w.length != 3 || !w[1].matches("\\d{1,2}") || Integer.parseInt(w[1]) < 1 || Integer.parseInt(w[1]) > 31) throw bad("write it as monthly 1 18:00");
                    return new Schedule(Kind.MONTHLY, 0, time(w[2]), Set.of(), Integer.parseInt(w[1]), null);
                }
                case "once" -> {
                    if (w.length != 2) throw bad("write it as once 2026-12-24T18:00");
                    return new Schedule(Kind.ONCE, 0, null, Set.of(), 0, LocalDateTime.parse(w[1].toUpperCase(Locale.ROOT)));
                }
                default -> {
                    return null;
                }
            }
        } catch (DateTimeException e) {
            throw bad("\"" + text + "\" has no valid time in it. Examples: " + HELP);
        }
    }

    private static IllegalArgumentException bad(String text) {
        return new IllegalArgumentException(text);
    }

    static LocalTime time(String text) {
        return LocalTime.parse(text.length() == 4 ? "0" + text : text);
    }

    static Set<DayOfWeek> days(String text) {
        Set<DayOfWeek> out = EnumSet.noneOf(DayOfWeek.class);
        for (String d : text.split(",")) {
            DayOfWeek found = null;
            for (DayOfWeek day : DayOfWeek.values()) if (d.length() >= 3 && day.name().startsWith(d.toUpperCase(Locale.ROOT))) found = day;
            if (found == null) throw bad("\"" + d + "\" is not a day. Use mon, tue, wed, thu, fri, sat, sun");
            out.add(found);
        }
        return out;
    }

    /** The first time after {@code after}, or -1 when there is none. {@code every} counts from {@code last}, the time it was due before. */
    public long next(long last, long after, ZoneId zone) {
        if (kind == Kind.EVERY) {
            long from = last > 0 && last <= after ? last : after;
            return from + ((after - from) / seconds + 1) * seconds;
        }
        if (kind == Kind.ONCE) {
            long then = at.atZone(zone).toEpochSecond();
            return then > after ? then : -1;
        }
        LocalDate day = Instant.ofEpochSecond(after).atZone(zone).toLocalDate();
        for (int i = 0; i < 64; i++, day = day.plusDays(1)) {
            boolean fits = switch (kind) {
                case WEEKLY -> days.contains(day.getDayOfWeek());
                // The 31st means the last day in a shorter month.
                case MONTHLY -> day.getDayOfMonth() == Math.min(dayOfMonth, YearMonth.from(day).lengthOfMonth());
                default -> true;
            };
            if (!fits) continue;
            long then = ZonedDateTime.of(day, time, zone).toEpochSecond();
            if (then > after) return then;
        }
        return -1;
    }
}
