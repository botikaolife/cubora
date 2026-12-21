package com.mcserver.discordbot.support;

import java.util.HashMap;
import java.util.Map;

/**
 * A per-key cooldown with the clock passed in, so it is testable. In memory on purpose: a restart
 * only lets a member post once sooner, which costs nothing. Used for suggestions and reports.
 */
public final class UserCooldown {

    public static final int MAX_SECONDS = 3600;
    private static final int PRUNE_AT = 1000;

    private final Map<String, Long> readyAt = new HashMap<>();

    /** A configured number of seconds kept in 0..3600; a missing or unusable value gives {@code fallback}. */
    public static int seconds(Integer configured, int fallback) {
        if (configured == null) return fallback;
        return Math.max(0, Math.min(MAX_SECONDS, configured));
    }

    /**
     * Uses the cooldown for {@code key}.
     *
     * @return 0 when the use is allowed (and now recorded), else the whole seconds still to wait (at least 1)
     */
    public synchronized long tryUse(String key, long nowMillis, int cooldownSeconds) {
        if (cooldownSeconds <= 0) return 0;
        Long ready = readyAt.get(key);
        if (ready != null && ready > nowMillis) {
            return Math.max(1, (ready - nowMillis + 999) / 1000);
        }
        if (readyAt.size() >= PRUNE_AT) readyAt.values().removeIf(t -> t <= nowMillis);
        readyAt.put(key, nowMillis + cooldownSeconds * 1000L);
        return 0;
    }

    /** Gives the key its use back (a post that failed to send should not cost the member their turn). */
    public synchronized void forget(String key) {
        readyAt.remove(key);
    }

    synchronized int size() { return readyAt.size(); }
}
