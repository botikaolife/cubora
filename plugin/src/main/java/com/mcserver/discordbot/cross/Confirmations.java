package com.mcserver.discordbot.cross;

import java.security.SecureRandom;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Actions waiting for a button. Each can be taken once, only by the person who asked for it, and only for a minute.
 * They live in memory, so a restart cancels them.
 */
public final class Confirmations<T> {

    public static final long TTL_SECONDS = 60;

    private record Pending<T>(String userId, T action, long expires) { }

    private final Map<String, Pending<T>> pending = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final LongSupplier clock;

    public Confirmations() {
        this(CrossContext::now);
    }

    public Confirmations(LongSupplier clock) {
        this.clock = clock;
    }

    /** Stores the action, replacing an earlier one of the same person, and returns its token. */
    public String ask(String userId, T action) {
        long now = clock.getAsLong();
        pending.values().removeIf(p -> p.expires() < now || p.userId().equals(userId));
        String token = Long.toHexString(random.nextLong() & Long.MAX_VALUE);
        pending.put(token, new Pending<>(userId, action, now + TTL_SECONDS));
        return token;
    }

    /** The action, removed so a second press finds nothing; null when used, expired or somebody else's. */
    public T take(String userId, String token) {
        Pending<T> p = pending.get(token);
        if (p == null || !p.userId().equals(userId) || !pending.remove(token, p)) return null;
        return p.expires() < clock.getAsLong() ? null : p.action();
    }
}
