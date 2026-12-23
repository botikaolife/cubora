package com.mcserver.discordbot.game.util;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

/** Open invitations to a group (an island, a faction), kept in memory and expiring. Main thread only. */
public final class Invites {

    public static final long MILLIS = 120_000;

    private final LongSupplier clock;
    private final Map<UUID, Map<Long, Long>> byPlayer = new HashMap<>();

    public Invites() {
        this(System::currentTimeMillis);
    }

    public Invites(LongSupplier clock) {
        this.clock = clock;
    }

    /** False when that invitation is already open, so invites cannot be used to spam someone. */
    public boolean add(UUID player, long group) {
        Map<Long, Long> open = byPlayer.computeIfAbsent(player, k -> new HashMap<>());
        long now = clock.getAsLong();
        open.values().removeIf(until -> until < now);
        return open.putIfAbsent(group, now + MILLIS) == null;
    }

    /** Uses up an invitation; false when there is none or it expired. */
    public boolean take(UUID player, long group) {
        Map<Long, Long> open = byPlayer.get(player);
        Long until = open == null ? null : open.remove(group);
        return until != null && until >= clock.getAsLong();
    }

    public void clear() {
        byPlayer.clear();
    }
}
