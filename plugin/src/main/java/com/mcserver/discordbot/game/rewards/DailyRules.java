package com.mcserver.discordbot.game.rewards;

/** Pure streak and payout rules for the daily reward. Days are UTC epoch days. */
public final class DailyRules {

    private DailyRules() { }

    /**
     * The streak a claim on {@code today} gets. Claiming the day after the last claim continues the streak; any gap
     * starts again at 1. Returns 0 when {@code today} was already claimed.
     *
     * @param lastDay    day of the previous claim, or a negative number if there is none
     * @param lastStreak streak of the previous claim
     */
    public static long nextStreak(long lastDay, long lastStreak, long today) {
        if (lastDay == today) return 0;
        if (lastDay >= 0 && lastDay == today - 1) return Math.max(1, lastStreak) + 1;
        return 1;
    }

    /** Payout in cents: base plus a bonus for each streak day after the first, counting at most {@code capDays} of them. */
    public static long payout(long baseCents, long bonusCents, long streak, long capDays) {
        long extraDays = Math.max(0, Math.min(streak - 1, Math.max(0, capDays)));
        long bonus = Math.max(0, bonusCents);
        if (extraDays > 0 && bonus > (Long.MAX_VALUE - Math.max(0, baseCents)) / extraDays) return Long.MAX_VALUE;
        return Math.max(0, baseCents) + bonus * extraDays;
    }

    /** The streak still counts if the player claims today: their last claim was today or yesterday. */
    public static long currentStreak(long lastDay, long lastStreak, long today) {
        return lastDay >= 0 && (lastDay == today || lastDay == today - 1) ? lastStreak : 0;
    }
}
