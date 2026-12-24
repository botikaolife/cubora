package com.mcserver.discordbot.game.login;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Wrong passwords by name. After a few the name has to wait, each time longer, so guessing gets nowhere. By name and not
 * by address: behind a tunnel such as playit.gg everyone comes from the same one. Pure and safe on any thread.
 */
final class Tries {

    private static final long FIRST_WAIT = 60;
    private static final long LONGEST_WAIT = 15 * 60;

    private record Count(int wrong, long until) { }

    private final Map<String, Count> counts = new ConcurrentHashMap<>();

    /** Notes a wrong password. True when the name has to wait now. */
    boolean wrong(String key, int allowed, long now) {
        Count next = counts.compute(key, (k, c) -> {
            int wrong = c == null ? 1 : c.wrong() + 1;
            if (wrong % allowed != 0) return new Count(wrong, c == null ? 0 : c.until());
            int round = Math.min(10, wrong / allowed - 1);
            return new Count(wrong, now + Math.min(LONGEST_WAIT, FIRST_WAIT << round));
        });
        return next.wrong() % allowed == 0;
    }

    /** Seconds until the name may try again, or 0. */
    long wait(String key, long now) {
        Count c = counts.get(key);
        return c == null ? 0 : Math.max(0, c.until() - now);
    }

    /** The right password: how many wrong ones there were since the last time. */
    int clear(String key) {
        Count c = counts.remove(key);
        return c == null ? 0 : c.wrong();
    }
}
