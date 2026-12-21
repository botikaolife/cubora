package com.mcserver.discordbot.game.crates;

import com.mcserver.discordbot.game.progress.RewardSpec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.LongUnaryOperator;
import java.util.function.Predicate;

/**
 * Crates from {@code gameplay.crates.rewards}: one line per possible reward, {@code <crate> <weight> <reward>}, for
 * example {@code common 60 MONEY 25} or {@code rare 5 ITEM DIAMOND 3}. The chance of a reward is its weight over the
 * crate's total, and {@code /crate odds} shows it as a percentage. Pure.
 */
public final class CrateCatalog {

    public record Entry(long weight, RewardSpec reward) { }

    public record Parsed(Map<String, List<Entry>> crates, List<String> errors) { }

    private CrateCatalog() { }

    public static Parsed parse(List<?> lines, Predicate<String> isItem) {
        Map<String, List<Entry>> crates = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        if (lines != null) {
            for (Object raw : lines) {
                String line = raw == null ? "" : raw.toString().trim();
                if (line.isEmpty()) continue;
                String[] w = line.split("\\s+");
                String crate = w[0].toLowerCase(Locale.ROOT);
                long weight;
                try {
                    weight = w.length > 1 ? Long.parseLong(w[1]) : -1;
                } catch (NumberFormatException e) {
                    weight = -1;
                }
                RewardSpec reward = RewardSpec.parse(w, 2, isItem);
                if (!crate.matches("[a-z0-9_-]{1,32}") || weight < 1 || weight > 1_000_000 || reward == null) {
                    errors.add("\"" + line + "\": expected <crate> <weight> MONEY <amount> | ITEM <MATERIAL> <n> | KEY <crate> <n> | XP <n>");
                    continue;
                }
                crates.computeIfAbsent(crate, k -> new ArrayList<>()).add(new Entry(weight, reward));
            }
        }
        return new Parsed(crates, errors);
    }

    public static long totalWeight(List<Entry> entries) {
        long t = 0;
        for (Entry e : entries) t += e.weight();
        return t;
    }

    /** Percent chance of {@code entry}, to two decimals. */
    public static double percent(List<Entry> entries, Entry entry) {
        long total = totalWeight(entries);
        return total == 0 ? 0 : Math.round(entry.weight() * 10_000.0 / total) / 100.0;
    }

    /** Picks an entry; {@code random} returns a number in [0, bound). */
    public static Entry pick(List<Entry> entries, LongUnaryOperator random) {
        long roll = random.applyAsLong(totalWeight(entries));
        for (Entry e : entries) {
            if (roll < e.weight()) return e;
            roll -= e.weight();
        }
        return entries.get(entries.size() - 1);
    }
}
