package com.mcserver.discordbot.admin;

import java.util.Set;

/** Pure helpers for the stop/restart countdown (no Bukkit), so they can be unit tested. */
public final class CountdownMath {

    private static final Set<Integer> FINAL_SECONDS = Set.of(30, 15, 10, 5, 4, 3, 2, 1);

    private CountdownMath() { }

    /** Announce on every full minute and on the last 30/15/10/5..1 seconds. */
    public static boolean shouldAnnounce(int secondsLeft) {
        if (secondsLeft >= 60) return secondsLeft % 60 == 0;
        return FINAL_SECONDS.contains(secondsLeft);
    }

    /** 45 -> "45s", 90 -> "1m 30s", 120 -> "2m", 3700 -> "1h 1m". */
    public static String format(long seconds) {
        if (seconds < 0) seconds = 0;
        long h = seconds / 3600;
        long m = (seconds % 3600) / 60;
        long s = seconds % 60;
        if (h > 0) return m > 0 ? h + "h " + m + "m" : h + "h";
        if (m > 0) return s > 0 ? m + "m " + s + "s" : m + "m";
        return s + "s";
    }
}
