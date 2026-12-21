package com.mcserver.discordbot.game.rank;

import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Money;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The text of {@code /ranks}, as plain lines (no colour codes, no Bukkit types) so it is unit tested. The numbers come
 * from {@link RankLimits}, the same rules the teleports and homes use, so what a player is told is what is enforced.
 */
public final class RankView {

    /** The {@code config.yml} values a rank falls back to, in the units the plugin stores. */
    public record Baseline(int warmupSeconds, Map<String, Integer> cooldownSeconds, double rtpCost, String currency) { }

    private RankView() { }

    /**
     * What this rank itself changes, for the list of ranks: only the keys the rank sets, in a fixed order. A rank
     * that sets nothing says so (it still exists, for kits that ask for it).
     */
    public static String overrides(Rank rank, String currency) {
        List<String> parts = new ArrayList<>();
        rank.limit(Rank.HOMES).ifPresent(v -> parts.add("homes " + homes(v)));
        rank.limit(Rank.WARMUP).ifPresent(v -> parts.add("warm-up " + seconds(v, "instant")));
        rank.limit(Rank.RTP_COST).ifPresent(v -> parts.add("/rtp cost " + cost(v, currency)));
        List<String> cooldowns = new ArrayList<>();
        for (String kind : Rank.COOLDOWN_KINDS) {
            rank.limit(Rank.cooldownKey(kind)).ifPresent(v -> cooldowns.add(kind + " " + seconds(v, "none")));
        }
        if (!cooldowns.isEmpty()) parts.add("cooldowns " + String.join(", ", cooldowns));
        return parts.isEmpty() ? "no limit changes" : String.join("; ", parts);
    }

    /**
     * The limits that apply to one player. {@code homesLimit} is what {@code /sethome} enforces (-1 = unlimited): it
     * includes the {@code minecord.homes.<n>} permissions, which only the caller can read.
     */
    public static List<String> effective(Optional<Rank> mine, int homesLimit, Baseline base) {
        List<String> lines = new ArrayList<>();
        lines.add("Homes: " + homes(homesLimit));
        lines.add("Teleport warm-up: " + seconds(RankLimits.warmup(mine, base.warmupSeconds()), "instant"));
        List<String> cooldowns = new ArrayList<>();
        for (String kind : Rank.COOLDOWN_KINDS) {
            int config = base.cooldownSeconds().getOrDefault(kind, 0);
            cooldowns.add(kind + " " + seconds(RankLimits.cooldown(mine, kind, config), "none"));
        }
        lines.add("Teleport cooldowns: " + String.join(", ", cooldowns));
        lines.add("/rtp cost: " + cost(RankLimits.rtpCostCents(mine, base.rtpCost()), base.currency()));
        return lines;
    }

    /** {@code /ranks} for a player: their rank, their limits, then every rank. */
    public static List<String> forPlayer(RankSet ranks, Optional<Rank> mine, int homesLimit, Baseline base) {
        if (ranks.isEmpty()) return List.of("No ranks are set up on this server.");
        List<String> lines = new ArrayList<>();
        lines.add(mine.map(r -> "Your rank: " + r.display()).orElse("You have no rank, so the server's normal limits apply."));
        lines.addAll(effective(mine, homesLimit, base));
        lines.addAll(catalogue(ranks, mine, base.currency()));
        return lines;
    }

    /** Every rank, highest weight first, with what it changes. {@code mine} marks the viewer's own rank; empty for the console. */
    public static List<String> catalogue(RankSet ranks, Optional<Rank> mine, String currency) {
        if (ranks.isEmpty()) return List.of("No ranks are set up on this server.");
        List<String> lines = new ArrayList<>();
        lines.add("Ranks, highest first:");
        for (Rank rank : ranks.ranks()) {
            boolean you = mine.isPresent() && mine.get().id().equals(rank.id());
            lines.add(rank.display() + (rank.isDefault() ? " (default)" : "") + (you ? " (you)" : "")
                    + ": " + overrides(rank, currency));
        }
        return lines;
    }

    private static String homes(long value) {
        return value < 0 ? "unlimited" : String.valueOf(value);
    }

    private static String seconds(long value, String zero) {
        return value <= 0 ? zero : Durations.format(value);
    }

    private static String cost(long cents, String currency) {
        return cents <= 0 ? "free" : Money.format(cents, currency);
    }
}
