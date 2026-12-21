package com.mcserver.discordbot.game.rank;

import com.mcserver.discordbot.game.util.Durations;

import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeMap;

/**
 * Pure checks for one {@code ranks.yml} entry (no Bukkit types, so they can be unit tested). Every method throws
 * {@link IllegalArgumentException} with a message an admin can act on; {@link RankSet#parse} skips the rank and
 * reports it. A key that is not a known limit is an error, never ignored: an ignored setting looks like it works.
 */
public final class RankSpec {

    public static final int MAX_WEIGHT = 1_000_000;
    public static final int MAX_HOMES = 10_000;
    /** A warm-up or cooldown above one year is a typo. */
    public static final long MAX_SECONDS = 31_536_000L;
    /** Largest {@code rtp-cost}, same ceiling as a kit price. */
    public static final double MAX_COST = 1_000_000_000_000.0;
    public static final int MAX_DISPLAY = 32;

    private static final Set<String> KEYS = Set.of("weight", "display", "default", Rank.HOMES, Rank.WARMUP,
            Rank.RTP_COST, "cooldowns");

    private static final String KNOWN_KEYS = "cooldowns, default, display, homes, rtp-cost, warmup, weight";

    private RankSpec() { }

    public static void checkId(String id) {
        if (id == null || !id.matches("[A-Za-z0-9_-]{1,24}")) {
            throw new IllegalArgumentException("rank names may use letters, numbers, - and _ (1 to 24 characters)");
        }
    }

    /** A whole number from 0 to {@link #MAX_WEIGHT}; a missing weight is 0. */
    public static int weight(Object raw) {
        if (raw == null) return 0;
        long value = wholeNumber(raw, "weight");
        if (value < 0 || value > MAX_WEIGHT) {
            throw new IllegalArgumentException("weight '" + raw + "' must be from 0 to " + MAX_WEIGHT);
        }
        return (int) value;
    }

    /** The name shown to players: the text, or the rank name when none is given. Colour codes are not interpreted here. */
    public static String display(Object raw, String id) {
        if (raw == null) return id;
        String text = String.valueOf(raw).trim();
        if (text.isEmpty() || text.length() > MAX_DISPLAY) {
            throw new IllegalArgumentException("display '" + raw + "' must be 1 to " + MAX_DISPLAY + " characters");
        }
        return text;
    }

    /** {@code true} or {@code false} (a missing value is false). A text such as "yes" is refused, not guessed. */
    public static boolean flag(Object raw, String what) {
        if (raw == null) return false;
        if (raw instanceof Boolean b) return b;
        throw new IllegalArgumentException(what + " '" + raw + "' must be true or false");
    }

    /** A home limit: a whole number from 0 to {@link #MAX_HOMES}, or {@code unlimited} (stored as {@link Rank#UNLIMITED}). */
    public static long homes(Object raw) {
        if (raw instanceof String s && s.trim().equalsIgnoreCase("unlimited")) return Rank.UNLIMITED;
        long value = wholeNumber(raw, "homes");
        if (value < 0 || value > MAX_HOMES) {
            throw new IllegalArgumentException("homes '" + raw + "' must be from 0 to " + MAX_HOMES + " or 'unlimited'");
        }
        return value;
    }

    /**
     * Seconds for a warm-up or cooldown: a whole number, or a time such as {@code 30s}, {@code 5m}, {@code 1h}.
     * {@code none} and YAML's {@code no}/{@code false} mean 0. A negative number or {@code true} is refused.
     */
    public static long seconds(Object raw, String what) {
        String hint = what + " '" + raw + "' is not a number of seconds or a time like 5m";
        if (raw instanceof Boolean b) {
            if (!b) return 0;
            throw new IllegalArgumentException(hint);
        }
        long value;
        if (raw instanceof Number) {
            value = wholeNumber(raw, what);
        } else {
            String text = raw == null ? "" : String.valueOf(raw).trim().toLowerCase(Locale.ROOT);
            if (text.equals("none") || text.equals("no")) return 0;
            OptionalLong parsed = Durations.parseSeconds(text);
            if (parsed.isEmpty()) throw new IllegalArgumentException(hint);
            value = parsed.getAsLong();
        }
        if (value < 0 || value > MAX_SECONDS) {
            throw new IllegalArgumentException(what + " '" + raw + "' must be from 0 to " + MAX_SECONDS + " seconds");
        }
        return value;
    }

    /** A money amount (0 = free) in whole cents. NaN, infinite, negative, absurd or non-numeric values are refused. */
    public static long cost(Object raw) {
        if (!(raw instanceof Number n)) throw new IllegalArgumentException("rtp-cost '" + raw + "' is not a number");
        double d = n.doubleValue();
        if (Double.isNaN(d) || Double.isInfinite(d) || d < 0 || d > MAX_COST) {
            throw new IllegalArgumentException("rtp-cost '" + raw + "' must be a number from 0 to " + (long) MAX_COST);
        }
        return Math.round(d * 100);
    }

    /**
     * Builds one rank from its YAML map. {@code raw} holds the plain keys ({@code weight}, {@code display},
     * {@code default}, {@code homes}, {@code warmup}, {@code rtp-cost}) and an optional {@code cooldowns} map.
     */
    public static Rank parse(String id, Map<?, ?> raw) {
        checkId(id);
        for (Object key : raw.keySet()) {
            if (!KEYS.contains(String.valueOf(key))) {
                throw new IllegalArgumentException("unknown key '" + key + "' (known: " + KNOWN_KEYS + ")");
            }
        }
        Map<String, Long> limits = new TreeMap<>();
        if (raw.containsKey(Rank.HOMES)) limits.put(Rank.HOMES, homes(raw.get(Rank.HOMES)));
        if (raw.containsKey(Rank.WARMUP)) limits.put(Rank.WARMUP, seconds(raw.get(Rank.WARMUP), "warmup"));
        if (raw.containsKey(Rank.RTP_COST)) limits.put(Rank.RTP_COST, cost(raw.get(Rank.RTP_COST)));
        Object cooldowns = raw.get("cooldowns");
        if (cooldowns != null) {
            if (!(cooldowns instanceof Map<?, ?> map)) {
                throw new IllegalArgumentException("cooldowns must list kinds, for example 'rtp: 5m'");
            }
            for (Map.Entry<?, ?> e : map.entrySet()) {
                String kind = String.valueOf(e.getKey());
                if (!Rank.COOLDOWN_KINDS.contains(kind)) {
                    throw new IllegalArgumentException("cooldown kind '" + kind + "' is not one of "
                            + String.join(", ", Rank.COOLDOWN_KINDS));
                }
                limits.put(Rank.cooldownKey(kind), seconds(e.getValue(), "cooldown " + kind));
            }
        }
        return new Rank(id, weight(raw.get("weight")), display(raw.get("display"), id),
                flag(raw.get("default"), "default"), limits);
    }

    private static long wholeNumber(Object raw, String what) {
        if (!(raw instanceof Number n)) throw new IllegalArgumentException(what + " '" + raw + "' is not a number");
        double d = n.doubleValue();
        if (Double.isNaN(d) || Double.isInfinite(d) || d != Math.rint(d) || Math.abs(d) > 9e15) {
            throw new IllegalArgumentException(what + " '" + raw + "' must be a whole number");
        }
        return n.longValue();
    }
}
