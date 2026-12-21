package com.mcserver.discordbot.game.jobs;

import com.mcserver.discordbot.game.util.Money;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;

/**
 * Jobs and what they pay, from {@code gameplay.jobs.pay}: one line per action, {@code <job> <BREAK|KILL|FISH> <target> <money> <xp>}.
 * A target is a material or entity name, may use {@code *} as a wildcard ({@code *_LOG}, {@code *_ORE}), or is {@code ANY}.
 * Pure: levels, pay multipliers and matching live here too.
 */
public final class JobCatalog {

    public enum Action { BREAK, KILL, FISH }

    public record Entry(String job, Action action, String target, long cents, long xp) { }

    public record Parsed(Map<String, List<Entry>> jobs, List<String> errors) { }

    private JobCatalog() { }

    public static Parsed parse(List<?> lines) {
        Map<String, List<Entry>> jobs = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        if (lines != null) {
            for (Object raw : lines) {
                String line = raw == null ? "" : raw.toString().trim();
                if (line.isEmpty()) continue;
                String[] w = line.split("\\s+");
                if (w.length != 5) {
                    errors.add("\"" + line + "\": expected <job> <BREAK|KILL|FISH> <target> <money> <xp>");
                    continue;
                }
                String job = w[0].toLowerCase(Locale.ROOT);
                Action action;
                try {
                    action = Action.valueOf(w[1].toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    errors.add("\"" + line + "\": unknown action " + w[1]);
                    continue;
                }
                OptionalLong cents = Money.parse(w[3]);
                long xp;
                try {
                    xp = Long.parseLong(w[4]);
                } catch (NumberFormatException e) {
                    xp = -1;
                }
                if (!job.matches("[a-z0-9_-]{1,24}") || cents.isEmpty() || xp < 0 || xp > 100_000) {
                    errors.add("\"" + line + "\": bad job name, money or xp");
                    continue;
                }
                jobs.computeIfAbsent(job, k -> new ArrayList<>()).add(new Entry(job, action, w[2].toUpperCase(Locale.ROOT), cents.getAsLong(), xp));
            }
        }
        return new Parsed(jobs, errors);
    }

    /** First entry of {@code job} matching the action and name, or null. */
    public static Entry match(List<Entry> entries, Action action, String name) {
        if (entries == null) return null;
        for (Entry e : entries) if (e.action() == action && glob(e.target(), name)) return e;
        return null;
    }

    static boolean glob(String pattern, String name) {
        if (pattern.equals("ANY")) return true;
        String regex = "\\Q" + pattern.replace("*", "\\E.*\\Q") + "\\E";
        return name.toUpperCase(Locale.ROOT).matches(regex);
    }

    /** Level 1 at 0 xp; level n needs 100 * (n-1)^2 xp. */
    public static int level(long xp) {
        return (int) Math.floor(Math.sqrt(Math.max(0, xp) / 100.0)) + 1;
    }

    public static long xpFor(int level) {
        long l = Math.max(0, level - 1L);
        return 100 * l * l;
    }

    /** Pay after the level bonus: {@code bonusPercent} more per level above 1, counting at most {@code maxLevel}. */
    public static long pay(long cents, int level, long bonusPercent, long maxLevel) {
        long levels = Math.max(0, Math.min(level, Math.max(1, maxLevel)) - 1);
        return cents * (100 + levels * Math.max(0, bonusPercent)) / 100;
    }
}
