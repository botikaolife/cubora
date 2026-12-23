package com.mcserver.discordbot.game.rank;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;

/**
 * One rank from {@code ranks.yml}: a name, a weight (higher wins) and the limits it overrides. A limit the rank does
 * not mention is not stored, so the caller falls back to {@code config.yml}. Pure data, no Bukkit types.
 *
 * <p>Limit values are stored in the unit the plugin uses: a count for {@link #HOMES} ({@link #UNLIMITED} = no limit),
 * seconds for the warm-up and the cooldowns, whole cents for {@link #RTP_COST}.
 */
public record Rank(String id, int weight, String display, boolean isDefault, Map<String, Long> limits) {

    public static final String HOMES = "homes";
    public static final String WARMUP = "warmup";
    public static final String RTP_COST = "rtp-cost";
    /** Prefix of the per-kind cooldown keys: {@code cooldown.home}, {@code cooldown.rtp}, ... */
    public static final String COOLDOWN = "cooldown.";
    static final String PERMISSION_PREFIX = "minecord.rank.";
    /** The value stored for "no limit" (homes only). */
    public static final long UNLIMITED = -1;

    /** The teleport kinds a rank can set a cooldown for. Same names as {@code gameplay.teleport.cooldowns}. */
    public static final List<String> COOLDOWN_KINDS = List.of("home", "warp", "spawn", "tpa", "back", "rtp");

    public Rank {
        limits = Map.copyOf(limits);
    }

    public static String cooldownKey(String kind) {
        return COOLDOWN + kind;
    }

    /** The permission that puts a player in this rank. */
    public String permission() {
        return PERMISSION_PREFIX + id.toLowerCase(Locale.ROOT);
    }

    /** The value this rank sets for {@code key}, or empty when it leaves it to {@code config.yml}. */
    public OptionalLong limit(String key) {
        Long value = limits.get(key);
        return value == null ? OptionalLong.empty() : OptionalLong.of(value);
    }

    /** The value this rank sets for {@code key}, or {@code fallback} (the {@code config.yml} value) when it sets none. */
    public long limitOr(String key, long fallback) {
        Long value = limits.get(key);
        return value == null ? fallback : value;
    }
}
