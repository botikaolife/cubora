package com.mcserver.discordbot.game.island;

import com.mcserver.discordbot.game.progress.RewardSpec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/** Island challenges, block values and prices from config.yml. Pure. */
public final class IslandRules {

    public static final int POINTS_PER_LEVEL = 100;

    /** @param material the items handed in */
    public record Challenge(String id, String material, int count, RewardSpec reward) { }

    /** @param problems one text per line that was skipped */
    public record Config(Map<String, Challenge> challenges, Map<String, Integer> values, List<String> problems) { }

    private IslandRules() { }

    /** Challenges are {@code <id> <MATERIAL> <count> <reward>}; values are {@code <MATERIAL> <points>}. */
    public static Config parse(List<String> challengeLines, List<String> valueLines, Predicate<String> isItem) {
        Map<String, Challenge> challenges = new LinkedHashMap<>();
        Map<String, Integer> values = new LinkedHashMap<>();
        List<String> problems = new ArrayList<>();
        for (String line : challengeLines) {
            String[] w = line.strip().split("\\s+");
            int count = w.length > 2 ? number(w[2], 64 * 36) : -1;
            String id = w[0].toLowerCase(Locale.ROOT);
            RewardSpec reward = RewardSpec.parse(w, 3, isItem);
            if (count < 1 || reward == null || !id.matches("[a-z0-9_-]{1,32}") || !isItem.test(w[1].toUpperCase(Locale.ROOT)) || challenges.containsKey(id)) {
                problems.add(line);
            } else challenges.put(id, new Challenge(id, w[1].toUpperCase(Locale.ROOT), count, reward));
        }
        for (String line : valueLines) {
            String[] w = line.strip().split("\\s+");
            int points = w.length == 2 ? number(w[1], 1_000_000) : -1;
            if (points < 1 || !isItem.test(w[0].toUpperCase(Locale.ROOT))) problems.add(line);
            else values.put(w[0].toUpperCase(Locale.ROOT), points);
        }
        return new Config(challenges, values, problems);
    }

    private static int number(String raw, int max) {
        try {
            int n = Integer.parseInt(raw);
            return n < 1 || n > max ? -1 : n;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static long level(long points) {
        return points / POINTS_PER_LEVEL;
    }

    /** The first upgrade costs {@code base}, the second twice that, and so on. In cents. */
    public static long upgradeCents(long base, int upgradesSoFar) {
        return Math.max(0, base) * 100 * (Math.max(0, upgradesSoFar) + 1L);
    }

    /** The side after one more upgrade, or the same side when it is already the largest. Always even, so it stays centred. */
    public static int nextSize(int size, int step, int max) {
        int next = Math.min(size + Math.max(2, step), max);
        next -= next % 2;
        return Math.max(size, next);
    }

    /** Seconds until an island can be helped again; 0 when it can now. A clock that was set back does not lock anyone out. */
    static long helpWait(long last, long wait, long now) {
        return last <= 0 || last > now ? 0 : Math.max(0, last + wait - now);
    }

    /** What the generator gives instead of cobblestone for a number from 0 to 999, or null for plain cobblestone. */
    static String ore(int drawn) {
        String[] ores = {"COAL_ORE", "IRON_ORE", "COPPER_ORE", "REDSTONE_ORE", "LAPIS_ORE", "GOLD_ORE", "DIAMOND_ORE", "EMERALD_ORE"};
        int[] chance = {50, 30, 20, 10, 8, 8, 3, 1};
        for (int i = 0; i < ores.length; i++) {
            if (drawn < chance[i]) return ores[i];
            drawn -= chance[i];
        }
        return null;
    }
}
