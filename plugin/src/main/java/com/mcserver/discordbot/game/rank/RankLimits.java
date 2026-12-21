package com.mcserver.discordbot.game.rank;

import java.util.Optional;
import java.util.function.Predicate;

/**
 * The rules that turn "a player's rank (maybe none) + the {@code config.yml} value" into the value that applies.
 * Pure, so every limit the ranks touch is unit tested without Bukkit. A rank only overrides what it lists; a listed
 * {@code 0} is a real 0 (instant warm-up, free random teleport), never "unset".
 */
public final class RankLimits {

    private RankLimits() { }

    /** Homes the rank allows, or {@code configDefault}; -1 = unlimited. Permission extras are added by the caller. */
    public static int homes(Optional<Rank> rank, int configDefault) {
        long value = rank.map(r -> r.limitOr(Rank.HOMES, configDefault)).orElse((long) configDefault);
        return value < 0 ? -1 : (int) Math.min(value, RankSpec.MAX_HOMES);
    }

    /** Teleport warm-up in seconds. */
    public static int warmup(Optional<Rank> rank, int configSeconds) {
        return seconds(rank.map(r -> r.limitOr(Rank.WARMUP, configSeconds)).orElse((long) configSeconds));
    }

    /** Cooldown in seconds for one teleport kind ({@code home}, {@code warp}, {@code spawn}, {@code tpa}, {@code back}, {@code rtp}). */
    public static int cooldown(Optional<Rank> rank, String kind, int configSeconds) {
        return seconds(rank.map(r -> r.limitOr(Rank.cooldownKey(kind), configSeconds)).orElse((long) configSeconds));
    }

    /** Random-teleport cost in cents; 0 = free. */
    public static long rtpCostCents(Optional<Rank> rank, double configCost) {
        long configCents = centsOf(configCost);
        return Math.max(0, rank.map(r -> r.limitOr(Rank.RTP_COST, configCents)).orElse(configCents));
    }

    /** {@code gameplay.rtp.cost} (a number such as 2.5) in whole cents; zero, negative or not a number mean free. */
    public static long centsOf(double cost) {
        return cost > 0 ? Math.round(cost * 100) : 0;
    }

    /**
     * "Holds this rank permission" for {@link RankSet#resolve}: the node must be set on the player, not merely
     * answered true. Bukkit answers true for a node nobody declared when the player is an operator, which would put
     * every op in the highest rank. {@code isSet} is {@code Player#isPermissionSet}, {@code has} is {@code hasPermission}.
     */
    public static Predicate<String> holder(Predicate<String> isSet, Predicate<String> has) {
        return node -> isSet.test(node) && has.test(node);
    }

    private static int seconds(long value) {
        return (int) Math.max(0, Math.min(value, RankSpec.MAX_SECONDS));
    }
}
