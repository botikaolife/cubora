package com.mcserver.discordbot.game.ops;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Turns stored points and days into lines people can read, and says when a day was unusual. Pure. */
public final class Trend {

    /** One part of the time asked for; {@code points} is 0 when the server was off. */
    public record Slot(long from, long to, int points, double tps, double lowestTps, double mspt, int memory, int players) { }

    /** Days with fewer minutes than this say little about how many players come. */
    private static final int FULL_DAY = 600;
    private static final int MIN_USUAL = 5;
    private static final int MIN_DAYS = 3;

    private Trend() { }

    public static List<Slot> slots(List<OpsStore.Point> points, long from, long to, int count) {
        List<Slot> out = new ArrayList<>();
        long width = Math.max(1, (to - from + count - 1) / count);
        for (int i = 0; i < count; i++) {
            long a = from + i * width;
            long b = Math.min(to, a + width);
            int n = 0;
            int memory = 0;
            int players = 0;
            double tps = 0;
            double mspt = 0;
            double low = 20;
            for (OpsStore.Point p : points) {
                if (p.at() < a || p.at() >= b && !(b == to && p.at() == to)) continue;
                n++;
                tps += p.tps();
                mspt += p.mspt();
                low = Math.min(low, p.tps());
                memory = Math.max(memory, p.memory());
                players = Math.max(players, p.players());
            }
            out.add(new Slot(a, b, n, n == 0 ? 0 : tps / n, n == 0 ? 0 : low, n == 0 ? 0 : mspt / n, memory, players));
        }
        return out;
    }

    /** Ten small blocks, filled up to {@code value} of {@code max}. */
    public static String bar(double value, double max) {
        int full = max <= 0 ? 0 : (int) Math.round(Math.max(0, Math.min(1, value / max)) * 10);
        return "█".repeat(full) + "░".repeat(10 - full);
    }

    public static String number(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    /**
     * What was unusual about a day compared with the days before it, or null. Needs three full days to compare with, and
     * at least five players on a usual day, so a small server does not hear about every quiet Monday.
     */
    public static String unusual(OpsStore.Day day, List<OpsStore.Day> before, long percent) {
        if (percent <= 0 || day.minutes() < FULL_DAY) return null;
        List<OpsStore.Day> full = before.stream().filter(d -> d.minutes() >= FULL_DAY).limit(7).toList();
        if (full.size() < MIN_DAYS) return null;
        double usual = full.stream().mapToInt(OpsStore.Day::players).average().orElse(0);
        if (usual < MIN_USUAL) return null;
        long change = Math.round((day.players() - usual) * 100 / usual);
        if (Math.abs(change) < percent) return null;
        return day.players() + " players came on " + day.day() + ", " + Math.abs(change) + "% " + (change < 0 ? "fewer" : "more") + " than usual (about " + Math.round(usual) + ").";
    }
}
