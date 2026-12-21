package com.mcserver.discordbot.game.rank;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * All ranks from {@code ranks.yml}, checked as a group, and the rule that picks a player's rank. Immutable.
 *
 * <p><b>Which rank a player has:</b> the highest-weight rank whose permission {@code minecord.rank.<name>} the player
 * holds. A player holding none gets the rank marked {@code default: true}, if there is one; with no default rank they
 * get no overrides and every limit comes from {@code config.yml}. Whoever grants the permission (a permissions plugin
 * group, or {@code /lp user x permission set minecord.rank.vip}) decides the rank: Minecord stores no rank itself.
 */
public final class RankSet {

    public static final RankSet EMPTY = new RankSet(List.of(), null);

    private final List<Rank> byWeight;
    private final Rank defaultRank;

    private RankSet(List<Rank> byWeight, Rank defaultRank) {
        this.byWeight = List.copyOf(byWeight);
        this.defaultRank = defaultRank;
    }

    /**
     * Reads the {@code ranks:} section of ranks.yml. A rank that is unreadable is skipped on its own and reported
     * through {@code warn}; so is a second rank with the same name (any case), the same weight, or a second
     * {@code default: true}. Ranks are never merged or half-read. {@code null} or an empty section gives {@link #EMPTY}.
     */
    public static RankSet parse(Object section, Consumer<String> warn) {
        if (section == null) return EMPTY;
        if (!(section instanceof Map<?, ?> map)) {
            warn.accept("ranks: expected a list of ranks under 'ranks:', found '" + section + "'. No ranks loaded.");
            return EMPTY;
        }
        List<Rank> accepted = new ArrayList<>();
        Map<String, String> names = new HashMap<>();
        Map<Integer, String> weights = new HashMap<>();
        Rank defaultRank = null;
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            String id = String.valueOf(entry.getKey());
            String problem = null;
            Rank rank = null;
            if (!(entry.getValue() instanceof Map<?, ?> body)) {
                problem = "its settings are not a list of keys";
            } else {
                try {
                    rank = RankSpec.parse(id, body);
                } catch (IllegalArgumentException e) {
                    problem = e.getMessage();
                }
            }
            if (problem == null) {
                String lower = id.toLowerCase(Locale.ROOT);
                if (names.containsKey(lower)) {
                    problem = "the name is already used by '" + names.get(lower) + "'";
                } else if (weights.containsKey(rank.weight())) {
                    problem = "weight " + rank.weight() + " is already used by '" + weights.get(rank.weight())
                            + "' (weights must differ so the winner is clear)";
                } else if (rank.isDefault() && defaultRank != null) {
                    problem = "'" + defaultRank.id() + "' is already the default rank";
                }
            }
            if (problem != null) {
                warn.accept("ranks: '" + id + "' skipped: " + problem);
                continue;
            }
            names.put(id.toLowerCase(Locale.ROOT), id);
            weights.put(rank.weight(), id);
            if (rank.isDefault()) defaultRank = rank;
            accepted.add(rank);
        }
        accepted.sort(Comparator.comparingInt(Rank::weight).reversed());
        return accepted.isEmpty() ? EMPTY : new RankSet(accepted, defaultRank);
    }

    /** The player's rank, or empty when they hold no rank permission and there is no default rank. */
    public Optional<Rank> resolve(Predicate<String> hasPermission) {
        for (Rank rank : byWeight) {
            if (hasPermission.test(rank.permission())) return Optional.of(rank);
        }
        return Optional.ofNullable(defaultRank);
    }

    /** Every rank, highest weight first. */
    public List<Rank> ranks() {
        return byWeight;
    }

    public Optional<Rank> defaultRank() {
        return Optional.ofNullable(defaultRank);
    }

    public Optional<Rank> find(String id) {
        if (id == null) return Optional.empty();
        for (Rank rank : byWeight) {
            if (rank.id().equalsIgnoreCase(id)) return Optional.of(rank);
        }
        return Optional.empty();
    }

    public boolean isEmpty() {
        return byWeight.isEmpty();
    }
}
