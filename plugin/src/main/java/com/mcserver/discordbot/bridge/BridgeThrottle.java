package com.mcserver.discordbot.bridge;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A token bucket per key: a burst is let through, after that one message per refill period.
 * Refused messages are counted so the bridge can say that it skipped some. Memory is bounded. Pure.
 */
public final class BridgeThrottle {

    private static final int MAX_KEYS = 500;

    private static final class Bucket {
        double tokens;
        long last;
        int dropped;
    }

    private final int burst;
    private final long refillMillis;
    private final Map<String, Bucket> buckets = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Bucket> eldest) {
            return size() > MAX_KEYS;
        }
    };

    public BridgeThrottle(int burst, long refillMillis) {
        if (burst < 1 || refillMillis < 1) throw new IllegalArgumentException("burst and refill must be positive");
        this.burst = burst;
        this.refillMillis = refillMillis;
    }

    public synchronized boolean allow(String key, long nowMillis) {
        Bucket b = buckets.get(key);
        if (b == null) {
            b = new Bucket();
            b.tokens = burst;
            b.last = nowMillis;
            buckets.put(key, b);
        }
        // A clock that jumped backwards adds nothing.
        b.tokens = Math.min(burst, b.tokens + Math.max(0, nowMillis - b.last) / (double) refillMillis);
        b.last = nowMillis;
        if (b.tokens >= 1) {
            b.tokens -= 1;
            return true;
        }
        b.dropped++;
        return false;
    }

    /** How many messages were refused for this key since the last call; resets the count. */
    public synchronized int takeDropped(String key) {
        Bucket b = buckets.get(key);
        if (b == null) return 0;
        int n = b.dropped;
        b.dropped = 0;
        return n;
    }
}
