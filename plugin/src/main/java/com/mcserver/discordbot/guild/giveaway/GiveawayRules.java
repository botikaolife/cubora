package com.mcserver.discordbot.guild.giveaway;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure giveaway rules: durations and fair winner picks. */
public final class GiveawayRules {

    public static final int MAX_WINNERS = 20;
    public static final long MIN_SECONDS = 60;
    public static final long MAX_SECONDS = 60L * 60 * 24 * 60;

    private static final Pattern PART = Pattern.compile("(\\d+)\\s*([smhdw])");

    private GiveawayRules() { }

    /**
     * Seconds in a duration like {@code 30m}, {@code 2h}, {@code 1d12h} or {@code 1w}; -1 when it cannot be read.
     * A bare number is minutes.
     */
    public static long parseDuration(String raw) {
        if (raw == null) return -1;
        String text = raw.trim().toLowerCase(Locale.ROOT).replace(" ", "");
        if (text.isEmpty()) return -1;
        if (text.matches("\\d{1,7}")) return Long.parseLong(text) * 60;
        Matcher m = PART.matcher(text);
        long total = 0;
        int end = 0;
        while (m.find()) {
            if (m.start() != end) return -1;
            end = m.end();
            long n = Long.parseLong(m.group(1));
            if (n > 100_000) return -1;
            total += n * switch (m.group(2)) {
                case "s" -> 1L;
                case "m" -> 60L;
                case "h" -> 3600L;
                case "d" -> 86400L;
                default -> 604800L;
            };
        }
        return end == text.length() && total > 0 ? total : -1;
    }

    /** Why the duration is refused, or null. */
    public static String durationProblem(long seconds) {
        if (seconds < 0) return "I can't read that duration. Use something like 30m, 2h, 1d or 1d12h.";
        if (seconds < MIN_SECONDS) return "A giveaway runs at least one minute.";
        if (seconds > MAX_SECONDS) return "A giveaway runs at most 60 days.";
        return null;
    }

    /**
     * Up to {@code count} different winners from {@code entries}, never one of {@code exclude} (earlier winners on a
     * reroll). Each eligible entry has the same chance.
     */
    public static List<String> pick(Collection<String> entries, int count, Collection<String> exclude, Random random) {
        List<String> pool = new ArrayList<>();
        for (String e : entries) if (!exclude.contains(e) && !pool.contains(e)) pool.add(e);
        List<String> winners = new ArrayList<>();
        while (winners.size() < count && !pool.isEmpty()) {
            winners.add(pool.remove(random.nextInt(pool.size())));
        }
        return winners;
    }

    public static List<String> splitIds(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null || raw.isBlank()) return out;
        for (String s : raw.split(",")) if (!s.isBlank()) out.add(s.trim());
        return out;
    }
}
