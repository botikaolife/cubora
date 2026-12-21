package com.mcserver.discordbot.guild.antiraid;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * Spots a join flood: {@code joins} members joining within {@code seconds} starts raid mode for the server, which
 * lasts {@code raidSeconds} after the last join that kept it going (so a slow trickle of raiders keeps it on) or
 * until staff lift it. Pure and per server; time is passed in, so it is unit tested.
 */
public final class RaidDetector {

    public enum Result { NORMAL, RAID_STARTED, IN_RAID }

    private static final class State {
        final Deque<Long> joins = new ArrayDeque<>();
        long raidUntil;
    }

    private final Map<String, State> servers = new HashMap<>();

    /** Records a join at {@code now} (seconds) and says whether the server is, or just went, into raid mode. */
    public synchronized Result join(String guildId, long now, int joins, int seconds, int raidSeconds) {
        State s = servers.computeIfAbsent(guildId, g -> new State());
        s.joins.addLast(now);
        while (!s.joins.isEmpty() && s.joins.peekFirst() <= now - seconds) s.joins.pollFirst();
        // Never keep more than the threshold needs.
        while (s.joins.size() > Math.max(1, joins)) s.joins.pollFirst();
        boolean wasRaid = s.raidUntil > now;
        boolean flood = s.joins.size() >= Math.max(1, joins);
        if (wasRaid) {
            s.raidUntil = Math.max(s.raidUntil, now + raidSeconds);
            return Result.IN_RAID;
        }
        if (flood) {
            s.raidUntil = now + raidSeconds;
            return Result.RAID_STARTED;
        }
        return Result.NORMAL;
    }

    public synchronized boolean inRaid(String guildId, long now) {
        State s = servers.get(guildId);
        return s != null && s.raidUntil > now;
    }

    /** Seconds left in raid mode, 0 when not in one. */
    public synchronized long remaining(String guildId, long now) {
        State s = servers.get(guildId);
        return s == null ? 0 : Math.max(0, s.raidUntil - now);
    }

    /** Starts raid mode by hand (staff saw something the counter did not). */
    public synchronized void start(String guildId, long now, int raidSeconds) {
        servers.computeIfAbsent(guildId, g -> new State()).raidUntil = now + raidSeconds;
    }

    /** Ends raid mode and forgets the recent joins. */
    public synchronized void lift(String guildId) {
        State s = servers.get(guildId);
        if (s != null) {
            s.raidUntil = 0;
            s.joins.clear();
        }
    }

    /** True when a member joining during a raid should be removed: their account is younger than the limit (0 = everyone). */
    public static boolean suspicious(long accountAgeDays, long youngDays) {
        return youngDays <= 0 || accountAgeDays < youngDays;
    }
}
