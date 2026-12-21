package com.mcserver.discordbot.automod;

import java.util.HashMap;
import java.util.Map;

/**
 * Stops a burst from producing fifty warnings or log entries. Each key has its own clock, so a mild action
 * (a log entry for a duplicate) never shields a later, stronger one (a warning for a banned word).
 */
final class PunishCooldown {

    private static final int MAX_KEYS = 5000;

    private final long millis;
    private final Map<String, Long> last = new HashMap<>();

    PunishCooldown(long millis) {
        this.millis = millis;
    }

    /** True, and the clock restarts, if this key has not passed within the cooldown. */
    synchronized boolean ready(String key, long now) {
        if (last.size() > MAX_KEYS) last.values().removeIf(at -> now - at >= millis);
        Long before = last.get(key);
        if (before != null && now - before < millis) return false;
        last.put(key, now);
        return true;
    }
}
