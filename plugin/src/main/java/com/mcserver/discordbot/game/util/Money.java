package com.mcserver.discordbot.game.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.OptionalLong;

/** Money is stored as whole cents (a {@code long}); this class is the only place that parses or prints it. */
public final class Money {

    /** Nothing can hold more than this, which keeps every sum far away from long overflow. */
    public static final long MAX_CENTS = 1_000_000_000_000_00L; // 1 trillion

    private Money() { }

    /**
     * Parses "100", "12.5", "1,000", "2k", "1.5m", "3b". Returns empty for anything that is not a
     * positive amount with at most two decimals, or that is above {@link #MAX_CENTS}.
     */
    public static OptionalLong parse(String raw) {
        if (raw == null) return OptionalLong.empty();
        String text = raw.trim().toLowerCase(Locale.ROOT).replace("_", "");
        // Commas are thousands separators only ("1,000"). "12,50" must not silently become 1250.
        if (text.contains(",")) {
            if (!text.matches("\\d{1,3}(,\\d{3})+(\\.\\d+)?[kmb]?")) return OptionalLong.empty();
            text = text.replace(",", "");
        }
        if (text.isEmpty()) return OptionalLong.empty();
        BigDecimal multiplier = BigDecimal.ONE;
        char last = text.charAt(text.length() - 1);
        if (last == 'k') multiplier = BigDecimal.valueOf(1_000L);
        else if (last == 'm') multiplier = BigDecimal.valueOf(1_000_000L);
        else if (last == 'b') multiplier = BigDecimal.valueOf(1_000_000_000L);
        if (!multiplier.equals(BigDecimal.ONE)) text = text.substring(0, text.length() - 1);
        if (!text.matches("\\d+(\\.\\d+)?")) return OptionalLong.empty();
        try {
            BigDecimal value = new BigDecimal(text).multiply(multiplier);
            if (value.scale() > 2 && value.stripTrailingZeros().scale() > 2) return OptionalLong.empty();
            BigDecimal cents = value.movePointRight(2).setScale(0, RoundingMode.UNNECESSARY);
            if (cents.signum() <= 0 || cents.compareTo(BigDecimal.valueOf(MAX_CENTS)) > 0) return OptionalLong.empty();
            return OptionalLong.of(cents.longValueExact());
        } catch (ArithmeticException | NumberFormatException e) {
            return OptionalLong.empty();
        }
    }

    /** "$1,234.50"; whole amounts drop the decimals ("$1,234"). */
    public static String format(long cents, String symbol) {
        long abs = Math.abs(cents);
        long whole = abs / 100;
        long frac = abs % 100;
        String grouped = String.format(Locale.ROOT, "%,d", whole);
        String body = frac == 0 ? grouped : grouped + "." + (frac < 10 ? "0" : "") + frac;
        return (cents < 0 ? "-" : "") + symbol + body;
    }
}
