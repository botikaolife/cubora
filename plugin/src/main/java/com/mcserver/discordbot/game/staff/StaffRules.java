package com.mcserver.discordbot.game.staff;

import java.util.List;

/** Pure staff rules, unit tested without a server. */
public final class StaffRules {

    public static final long MAX_RESTART_SECONDS = 3_600;
    /** Seconds before a restart at which everyone is warned. */
    public static final List<Long> WARN_AT = List.of(3600L, 1800L, 900L, 600L, 300L, 120L, 60L, 30L, 15L, 10L, 5L, 4L, 3L, 2L, 1L);

    private StaffRules() { }

    /** True when a warning goes out with {@code remaining} seconds left, or when {@code remaining} equals the start. */
    public static boolean warnNow(long remaining, long start) {
        return remaining == start || WARN_AT.contains(remaining);
    }

    /**
     * The staff level a player has: the highest {@code n} (1 to 10) of the {@code minecord.staff.level.<n>} permissions
     * they hold, 0 when none. Higher can act on lower; equal or lower cannot.
     */
    public static int level(java.util.function.Predicate<String> has) {
        for (int n = 10; n >= 1; n--) if (has.test("minecord.staff.level." + n)) return n;
        return 0;
    }

    /**
     * Whether an actor may punish a target. The console always may; nobody may punish themselves; a player may only act
     * on someone with a strictly lower staff level. {@code targetLevel} is 0 for players who are offline (unknown).
     */
    public static boolean outranks(boolean console, boolean self, int actorLevel, int targetLevel) {
        if (console) return true;
        if (self) return false;
        return targetLevel == 0 || actorLevel > targetLevel;
    }
}
