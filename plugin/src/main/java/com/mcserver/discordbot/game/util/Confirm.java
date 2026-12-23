package com.mcserver.discordbot.game.util;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/** "Type it again to confirm" for destructive commands: a request holds for 30 seconds and can be used once. */
public final class Confirm {

    public static final long MILLIS = 30_000;

    private record Asked(String action, long until) { }

    private final LongSupplier clock;
    private final Map<Object, Asked> asked = new ConcurrentHashMap<>();

    public Confirm() {
        this(System::currentTimeMillis);
    }

    public Confirm(LongSupplier clock) {
        this.clock = clock;
    }

    /** True when {@code who} asked for exactly this action within the last 30 seconds; otherwise remembers the request. */
    public boolean check(Object who, String action) {
        long now = clock.getAsLong();
        Asked before = asked.remove(who);
        if (before != null && before.action().equals(action) && now <= before.until()) return true;
        asked.put(who, new Asked(action, now + MILLIS));
        return false;
    }

    public void clear() {
        asked.clear();
    }
}
