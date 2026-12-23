package com.mcserver.discordbot.game.bank;

/** Pure interest rules. Interest is daily, simple per day, on at most {@code capCents} of the balance. */
public final class BankRules {

    /** Most days paid at once after a long absence: a forgotten account does not snowball. */
    public static final int MAX_CATCH_UP_DAYS = 30;

    private BankRules() { }

    /**
     * Interest owed for the days between {@code lastDay} and {@code today}, compounded daily.
     *
     * @param basisPoints daily rate in 1/100 of a percent (10 = 0.10% a day)
     */
    public static long interest(long balanceCents, long lastDay, long today, long basisPoints, long capCents, long maxCents) {
        long days = Math.min(MAX_CATCH_UP_DAYS, Math.max(0, today - lastDay));
        if (days == 0 || basisPoints <= 0 || balanceCents <= 0) return 0;
        long balance = balanceCents;
        long total = 0;
        for (long d = 0; d < days; d++) {
            long earning = Math.min(balance, Math.max(0, capCents));
            long earned = earning * basisPoints / 10_000;
            if (earned <= 0) break;
            if (balance + earned > maxCents) earned = Math.max(0, maxCents - balance);
            balance += earned;
            total += earned;
        }
        return total;
    }
}
