package com.mcserver.discordbot.game.trade;

import com.mcserver.discordbot.game.util.Money;

/**
 * Money offers are set with clickable +/- buttons, because a vanilla client cannot open chat while a container window
 * is open (and closing the window cancels the trade). Amounts are in cents.
 */
final class TradeMoney {

    /** Left, right, shift-left, shift-right. */
    private static final long[] STEPS = {100L, 1_000L, 10_000L, 100_000L};

    private TradeMoney() { }

    static long step(boolean right, boolean shift) {
        return STEPS[(shift ? 2 : 0) + (right ? 1 : 0)];
    }

    /** {@code current + delta}, kept between 0 and the smaller of {@code cap} (e.g. the balance) and the global maximum. */
    static long adjust(long current, long delta, long cap) {
        long max = Math.max(0, Math.min(cap, Money.MAX_CENTS));
        long next = current + delta;
        if (next < 0) return 0;
        return Math.min(next, max);
    }
}
