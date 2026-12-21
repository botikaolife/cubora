package com.mcserver.discordbot.game.progress;

import com.mcserver.discordbot.game.util.Money;

import java.util.Locale;
import java.util.OptionalLong;
import java.util.function.Predicate;

/**
 * One reward, written in config as {@code MONEY <amount>}, {@code ITEM <MATERIAL> <count>}, {@code KEY <crate> <count>}
 * or {@code XP <season xp>}. Used by season tiers and crates. Pure.
 */
public record RewardSpec(Type type, String target, long amount) {

    public enum Type { MONEY, ITEM, KEY, XP }

    /** Parses the words starting at {@code from}; null when they are not a valid reward. */
    public static RewardSpec parse(String[] words, int from, Predicate<String> isItem) {
        if (words.length <= from) return null;
        Type type;
        try {
            type = Type.valueOf(words[from].toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
        int left = words.length - from;
        switch (type) {
            case MONEY -> {
                if (left != 2) return null;
                OptionalLong cents = Money.parse(words[from + 1]);
                return cents.isPresent() ? new RewardSpec(type, "", cents.getAsLong()) : null;
            }
            case XP -> {
                if (left != 2) return null;
                long n = number(words[from + 1], 1_000_000_000L);
                return n > 0 ? new RewardSpec(type, "", n) : null;
            }
            case ITEM -> {
                if (left != 3) return null;
                String material = words[from + 1].toUpperCase(Locale.ROOT);
                long n = number(words[from + 2], 64 * 36);
                return isItem.test(material) && n > 0 ? new RewardSpec(type, material, n) : null;
            }
            case KEY -> {
                if (left != 3) return null;
                String crate = words[from + 1].toLowerCase(Locale.ROOT);
                long n = number(words[from + 2], 1000);
                return crate.matches("[a-z0-9_-]{1,32}") && n > 0 ? new RewardSpec(type, crate, n) : null;
            }
            default -> {
                return null;
            }
        }
    }

    static long number(String raw, long max) {
        try {
            long n = Long.parseLong(raw.trim());
            return n < 1 || n > max ? -1 : n;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** "$50", "3 Diamond", "1 rare key", "40 season XP". */
    public String describe(String currencySymbol) {
        return switch (type) {
            case MONEY -> Money.format(amount, currencySymbol);
            case ITEM -> amount + " " + pretty(target);
            case KEY -> amount + " " + target + (amount == 1 ? " key" : " keys");
            case XP -> amount + " season XP";
        };
    }

    public static String pretty(String material) {
        StringBuilder out = new StringBuilder();
        for (String w : material.toLowerCase(Locale.ROOT).split("_")) {
            if (w.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return out.toString();
    }
}
