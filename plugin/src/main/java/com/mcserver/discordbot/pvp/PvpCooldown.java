package com.mcserver.discordbot.pvp;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Minimum time between two /pvp toggles of the same player, so nobody can flip PvP off
 * mid-fight and back on a second later. Memory only: a restart resets everyone, which is fine.
 * One instance is shared by the in-game command and the Discord command.
 */
public final class PvpCooldown {

    private final long cooldownMillis;
    private final Map<UUID, Long> lastToggle = new ConcurrentHashMap<>();

    /** @param cooldownSeconds 0 or less turns the cooldown off */
    public PvpCooldown(long cooldownSeconds) {
        this.cooldownMillis = Math.max(0, cooldownSeconds) * 1000L;
    }

    public boolean isEnabled() {
        return cooldownMillis > 0;
    }

    /** Whole seconds left (rounded up), or 0 if the player may toggle now. */
    public long remainingSeconds(UUID uuid, long nowMillis) {
        if (cooldownMillis <= 0) return 0;
        Long last = lastToggle.get(uuid);
        if (last == null) return 0;
        long left = last + cooldownMillis - nowMillis;
        return left <= 0 ? 0 : (left + 999) / 1000;
    }

    /** Remembers that the player just toggled. */
    public void markToggled(UUID uuid, long nowMillis) {
        if (cooldownMillis > 0) lastToggle.put(uuid, nowMillis);
    }

    /** Forget a player who left, to keep the map small. */
    public void forget(UUID uuid) {
        lastToggle.remove(uuid);
    }
}
