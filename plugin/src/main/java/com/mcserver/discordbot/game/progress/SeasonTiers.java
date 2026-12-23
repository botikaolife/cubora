package com.mcserver.discordbot.game.progress;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Seasonal reward track from {@code gameplay.seasons.tiers}: one line per tier, {@code <xp needed> <reward>}, for
 * example {@code 100 MONEY 50} or {@code 500 KEY rare 1}. Tiers are numbered from 1 in xp order. Pure.
 */
public final class SeasonTiers {

    public record Tier(int number, long xp, RewardSpec reward) { }

    public record Parsed(List<Tier> tiers, List<String> errors) { }

    private SeasonTiers() { }

    public static Parsed parse(List<?> lines, Predicate<String> isItem) {
        List<long[]> xps = new ArrayList<>();
        List<RewardSpec> rewards = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        if (lines != null) {
            for (Object raw : lines) {
                String line = raw == null ? "" : raw.toString().trim();
                if (line.isEmpty()) continue;
                String[] words = line.split("\\s+");
                long xp = RewardSpec.number(words[0], 1_000_000_000L);
                RewardSpec reward = RewardSpec.parse(words, 1, isItem);
                if (xp < 1 || reward == null || reward.type() == RewardSpec.Type.XP) {
                    errors.add("\"" + line + "\": expected <xp> MONEY <amount> | ITEM <MATERIAL> <n> | KEY <crate> <n>");
                    continue;
                }
                boolean duplicate = xps.stream().anyMatch(x -> x[0] == xp);
                if (duplicate) {
                    errors.add("\"" + line + "\": another tier already needs " + xp + " xp");
                    continue;
                }
                xps.add(new long[]{xp, rewards.size()});
                rewards.add(reward);
            }
        }
        xps.sort((a, b) -> Long.compare(a[0], b[0]));
        List<Tier> tiers = new ArrayList<>();
        for (long[] x : xps) tiers.add(new Tier(tiers.size() + 1, x[0], rewards.get((int) x[1])));
        return new Parsed(List.copyOf(tiers), errors);
    }

    /** Number of tiers {@code xp} has reached. */
    public static int reached(List<Tier> tiers, long xp) {
        int n = 0;
        for (Tier t : tiers) if (xp >= t.xp()) n++;
        return n;
    }
}
