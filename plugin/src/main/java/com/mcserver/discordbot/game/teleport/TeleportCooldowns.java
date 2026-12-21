package com.mcserver.discordbot.game.teleport;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * Per-player, per-kind teleport cooldowns ("home", "warp", "tpa", "rtp", "back", ...). Memory only: a restart
 * clears them. Pure Java so it can be unit tested; the clock is injectable.
 */
public final class TeleportCooldowns {

    private final Map<UUID, Map<String, Long>> until = new HashMap<>();
    private final LongSupplier clock;

    public TeleportCooldowns() {
        this(System::currentTimeMillis);
    }

    public TeleportCooldowns(LongSupplier clockMillis) {
        this.clock = clockMillis;
    }

    /** Starts (or restarts) a cooldown. {@code seconds <= 0} does nothing. */
    public void start(UUID player, String kind, int seconds) {
        if (seconds <= 0) return;
        until.computeIfAbsent(player, k -> new HashMap<>()).put(kind, clock.getAsLong() + seconds * 1000L);
    }

    /** Whole seconds left, rounded up; 0 when ready. */
    public long remainingSeconds(UUID player, String kind) {
        Map<String, Long> kinds = until.get(player);
        if (kinds == null) return 0;
        Long end = kinds.get(kind);
        if (end == null) return 0;
        long left = end - clock.getAsLong();
        if (left <= 0) {
            kinds.remove(kind);
            if (kinds.isEmpty()) until.remove(player);
            return 0;
        }
        return (left + 999) / 1000;
    }

    public void clear(UUID player) {
        until.remove(player);
    }
}
