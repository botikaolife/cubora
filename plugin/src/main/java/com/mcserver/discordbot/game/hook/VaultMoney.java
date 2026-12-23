package com.mcserver.discordbot.game.hook;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Vault counts money in fractions, Minecord in whole cents. Rounding never makes money. Pure. */
final class VaultMoney {

    private VaultMoney() { }

    /** Whole cents, or -1 when {@code amount} is not something that can be paid. */
    static long cents(double amount, boolean taking) {
        if (!Double.isFinite(amount) || amount < 0) return -1;
        // valueOf uses the shortest text of the number, so 0.1 is 0.1 and not a little more.
        BigDecimal cents = BigDecimal.valueOf(amount).movePointRight(2).setScale(0, taking ? RoundingMode.CEILING : RoundingMode.FLOOR);
        return cents.compareTo(BigDecimal.valueOf(Long.MAX_VALUE)) > 0 ? -1 : cents.longValueExact();
    }

    static double amount(long cents) {
        return cents / 100.0;
    }
}
