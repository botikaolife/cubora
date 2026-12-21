package com.mcserver.discordbot.game.teleport;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * The bookkeeping behind /tpa and /tpahere, with no Bukkit types: one outgoing request per sender (a new one
 * replaces the old), any number of incoming ones per target, expiry by time, and a minimum gap between two
 * requests from the same sender. Main-thread only. The clock is injectable for tests.
 */
public final class TpaRegistry {

    public enum Type { TPA, TPAHERE }

    public record Request(UUID from, UUID to, Type type, long expiresAtMillis) { }

    private final LongSupplier clock;
    /** Keyed by sender; insertion order = oldest first. */
    private final Map<UUID, Request> bySender = new LinkedHashMap<>();
    private final Map<UUID, Long> lastSentAt = new HashMap<>();

    public TpaRegistry() {
        this(System::currentTimeMillis);
    }

    public TpaRegistry(LongSupplier clockMillis) {
        this.clock = clockMillis;
    }

    /** Seconds the sender must still wait before sending another request (0 = may send). */
    public long sendWaitSeconds(UUID from, int intervalSeconds) {
        if (intervalSeconds <= 0) return 0;
        Long last = lastSentAt.get(from);
        if (last == null) return 0;
        long left = last + intervalSeconds * 1000L - clock.getAsLong();
        return left <= 0 ? 0 : (left + 999) / 1000;
    }

    /** Stores a request, replacing the sender's previous one, and returns the new request. */
    public Request put(UUID from, UUID to, Type type, int timeoutSeconds) {
        long now = clock.getAsLong();
        bySender.remove(from); // remove first so the new one moves to the end of the queue
        Request request = new Request(from, to, type, now + timeoutSeconds * 1000L);
        bySender.put(from, request);
        lastSentAt.put(from, now);
        return request;
    }

    public Request outgoing(UUID from) {
        Request r = bySender.get(from);
        if (r != null && expired(r)) {
            bySender.remove(from);
            return null;
        }
        return r;
    }

    /** Live requests addressed to {@code to}, oldest first. */
    public List<Request> incoming(UUID to) {
        List<Request> list = new ArrayList<>();
        for (Request r : bySender.values()) if (r.to().equals(to) && !expired(r)) list.add(r);
        return list;
    }

    /** True if {@code request} is still the sender's current request. */
    public boolean isCurrent(Request request) {
        return bySender.get(request.from()) == request;
    }

    public void remove(Request request) {
        bySender.remove(request.from(), request);
    }

    /** Removes everything that involves this player (they left). Returns what was removed. */
    public List<Request> removeAllFor(UUID player) {
        List<Request> gone = new ArrayList<>();
        for (Request r : bySender.values()) if (r.from().equals(player) || r.to().equals(player)) gone.add(r);
        gone.forEach(this::remove);
        lastSentAt.remove(player);
        return gone;
    }

    public void clear() {
        bySender.clear();
        lastSentAt.clear();
    }

    private boolean expired(Request r) {
        return clock.getAsLong() >= r.expiresAtMillis();
    }
}
