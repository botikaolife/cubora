package com.mcserver.discordbot.game.mine;

import com.mcserver.discordbot.game.util.Money;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.function.Predicate;

/** Mine fillings, the rank ladder and prices. Pure. */
public final class MineRules {

    /** @param cents what it costs to reach this rank from the one before; 0 for the first */
    public record Rank(String name, long cents) { }

    private MineRules() { }

    /**
     * Reads {@code "STONE 80, COAL_ORE 20"} into material weights, or null when any part is wrong. A material without a
     * number counts as 1.
     */
    public static Map<String, Integer> fill(String raw, Predicate<String> isBlock) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (String part : raw.split(",")) {
            String[] w = part.strip().split("\\s+");
            if (w.length < 1 || w.length > 2) return null;
            String name = w[0].toUpperCase(Locale.ROOT);
            int weight;
            try {
                weight = w.length == 2 ? Integer.parseInt(w[1].replace("%", "")) : 1;
            } catch (NumberFormatException e) {
                return null;
            }
            if (weight < 1 || weight > 1_000_000 || !isBlock.test(name) || out.putIfAbsent(name, weight) != null) return null;
        }
        return out.isEmpty() || out.size() > 30 ? null : out;
    }

    public static String fillText(Map<String, Integer> fill) {
        List<String> parts = new ArrayList<>();
        fill.forEach((name, weight) -> parts.add(name + " " + weight));
        return String.join(", ", parts);
    }

    /** The material for a roll between 0 (inclusive) and 1 (exclusive), by weight. */
    public static String pick(Map<String, Integer> fill, double roll) {
        long total = 0;
        for (int w : fill.values()) total += w;
        double at = roll * total;
        String last = null;
        for (Map.Entry<String, Integer> e : fill.entrySet()) {
            last = e.getKey();
            at -= e.getValue();
            if (at < 0) return last;
        }
        return last;
    }

    /**
     * The ladder from {@code <name> <cost>} lines, lowest first. The first rank is free. Lines that cannot be read are
     * added to {@code problems}.
     */
    public static List<Rank> ladder(List<String> lines, List<String> problems) {
        List<Rank> out = new ArrayList<>();
        for (String line : lines) {
            String[] w = line.strip().split("\\s+");
            boolean known = out.stream().anyMatch(r -> r.name().equalsIgnoreCase(w[0]));
            boolean free = w.length == 2 && w[1].equals("0");
            OptionalLong cents = w.length == 2 && !free ? Money.parse(w[1]) : OptionalLong.empty();
            if (w.length != 2 || known || !w[0].matches("[A-Za-z0-9_-]{1,16}") || (cents.isEmpty() && !free)) problems.add(line);
            else out.add(new Rank(w[0], out.isEmpty() ? 0 : cents.orElse(0)));
        }
        return out;
    }

    /** Position of a rank on the ladder, or -1. */
    public static int tier(List<Rank> ladder, String name) {
        for (int i = 0; i < ladder.size(); i++) if (ladder.get(i).name().equalsIgnoreCase(name)) return i;
        return -1;
    }

    /** A rank's price for someone with {@code prestige} prestiges, never above what a wallet can hold. */
    public static long price(long cents, int prestige, long percentPerPrestige) {
        double raised = cents * (1 + Math.max(0, prestige) * Math.max(0, percentPerPrestige) / 100.0);
        return raised >= Money.MAX_CENTS ? Money.MAX_CENTS : Math.round(raised);
    }

    /** Time to refill because enough was mined? {@code percent} 0 switches this off. */
    public static boolean emptied(long broken, long volume, long percent) {
        return percent > 0 && volume > 0 && broken * 100 >= volume * percent;
    }
}
