package com.mcserver.discordbot.game.gameevent;

import com.mcserver.discordbot.game.util.Durations;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;

/** Times, reminders, places and brackets of events. Pure. */
public final class EventRules {

    /** An event is still started this many seconds late (a short restart); after that it was missed. */
    public static final long LATE_SECONDS = 900;
    private static final long YEAR = 366L * 86_400;
    private static final DateTimeFormatter SHOWN = DateTimeFormatter.ofPattern("EEE d MMM HH:mm", Locale.ENGLISH);

    /** Players who meet, and players who go to the next round without playing. */
    public record Round(List<List<UUID>> groups, List<UUID> byes) { }

    private EventRules() { }

    /** The time zone of a setting; the server's own when it is empty or unknown. */
    public static ZoneId zone(String setting) {
        try {
            return setting == null || setting.isBlank() ? ZoneId.systemDefault() : ZoneId.of(setting.strip());
        } catch (DateTimeException e) {
            return ZoneId.systemDefault();
        }
    }

    /** "now", "30m", "18:00" (the next time it is that late) or "2026-12-24T18:00". Null when it is none, in the past or over a year away. */
    public static Long when(String text, long now, ZoneId zone) {
        long at;
        try {
            if (text.equalsIgnoreCase("now")) return now;
            if (text.matches("\\d{1,2}:\\d{2}")) {
                ZonedDateTime today = Instant.ofEpochSecond(now).atZone(zone);
                ZonedDateTime then = today.with(LocalTime.parse(text.length() == 4 ? "0" + text : text));
                at = (then.toEpochSecond() > now ? then : then.plusDays(1)).toEpochSecond();
            } else if (text.contains("T") || text.contains("t")) {
                at = LocalDateTime.parse(text.toUpperCase(Locale.ROOT)).atZone(zone).toEpochSecond();
            } else {
                if (!text.matches("\\d+[a-zA-Z]")) return null; // a bare number says nothing
                var seconds = Durations.parseSeconds(text);
                if (seconds.isEmpty()) return null;
                at = now + seconds.getAsLong();
            }
        } catch (DateTimeParseException e) {
            return null;
        }
        return at < now || at > now + YEAR ? null : at;
    }

    /** The next start of a repeated event after {@code now}, at the same time of day also when the clocks change. */
    public static long next(long startsAt, GameEvent.Repeat repeat, ZoneId zone, long now) {
        if (repeat == GameEvent.Repeat.NONE) return -1;
        int days = repeat == GameEvent.Repeat.DAILY ? 1 : 7;
        ZonedDateTime first = Instant.ofEpochSecond(startsAt).atZone(zone);
        long steps = Math.max(1, (now - startsAt) / (days * 86_400L));
        ZonedDateTime at = first.plusDays(steps * days);
        while (at.toEpochSecond() <= now) at = first.plusDays(++steps * days);
        return at.toEpochSecond();
    }

    public static String show(long at, ZoneId zone) {
        return Instant.ofEpochSecond(at).atZone(zone).format(SHOWN);
    }

    /** "30,10,1" as minutes; anything else in it is skipped. */
    public static List<Integer> minutes(String setting) {
        List<Integer> out = new ArrayList<>();
        for (String s : setting.split(",")) if (s.strip().matches("\\d{1,5}") && Integer.parseInt(s.strip()) > 0) out.add(Integer.parseInt(s.strip()));
        return out;
    }

    /** The reminder that became due after {@code before} and until {@code now}, in minutes; the latest when several did. 0 = none. */
    public static int reminder(long startsAt, List<Integer> minutes, long before, long now) {
        int due = 0;
        for (int m : minutes) {
            long at = startsAt - m * 60L;
            if (at > before && at <= now && (due == 0 || m < due)) due = m;
        }
        return due;
    }

    /** Splits players into even groups of at most {@code max}. A group smaller than {@code min} does not play and goes on. */
    public static Round round(List<UUID> players, int min, int max) {
        int size = Math.max(1, max);
        int count = (players.size() + size - 1) / size;
        boolean even = count > 0 && players.size() / count >= min;
        List<List<UUID>> groups = new ArrayList<>();
        List<UUID> byes = new ArrayList<>();
        int from = 0;
        for (int i = 0; i < count; i++) {
            int n = even ? players.size() / count + (i < players.size() % count ? 1 : 0) : Math.min(size, players.size() - from);
            List<UUID> group = List.copyOf(players.subList(from, from + n));
            from += n;
            if (n < min || n < 2) byes.addAll(group);
            else groups.add(group);
        }
        return new Round(groups, byes);
    }

    /** The place of each group in a ranking: two players sharing first are followed by third. */
    public static int place(List<List<UUID>> ranking, int group) {
        int place = 1;
        for (int i = 0; i < group; i++) place += ranking.get(i).size();
        return place;
    }

    /** "1. Ann, 2. Bob, 2. Cid" for the first {@code max} players. */
    public static String podium(List<List<UUID>> ranking, Function<UUID, String> names, int max) {
        List<String> out = new ArrayList<>();
        for (int g = 0; g < ranking.size(); g++) {
            for (UUID u : ranking.get(g)) {
                if (out.size() == max) return String.join(", ", out);
                out.add(place(ranking, g) + ". " + names.apply(u));
            }
        }
        return String.join(", ", out);
    }

    /** Season points for a place. */
    public static long points(int place, long first, long second, long third, long others) {
        return place == 1 ? first : place == 2 ? second : place == 3 ? third : others;
    }
}
