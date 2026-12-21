package com.mcserver.discordbot.game.kit;

/** Pure cooldown arithmetic for kits, so it can be unit-tested. */
public final class KitCooldown {

    /** Cooldown value meaning "one claim, ever". */
    public static final long ONCE = -1;

    private KitCooldown() { }

    /**
     * Seconds until the kit can be claimed again: 0 = ready now, {@link #ONCE} = already claimed and never available again.
     *
     * @param lastClaimed epoch seconds of the last claim, or null if never claimed
     * @param cooldown    seconds between claims, 0 for none, or {@link #ONCE}
     */
    public static long remaining(Long lastClaimed, long cooldown, long nowSeconds) {
        if (lastClaimed == null) return 0;
        if (cooldown == ONCE) return ONCE;
        if (cooldown <= 0) return 0;
        // Never more than one full cooldown: a claim stamped in the future (clock moved back) must not lock the kit for longer.
        return Math.min(cooldown, Math.max(0, lastClaimed + cooldown - nowSeconds));
    }

    /** True when the kit can be claimed now (never claimed, no cooldown, or the cooldown has run out). */
    public static boolean ready(Long lastClaimed, long cooldown, long nowSeconds) {
        return remaining(lastClaimed, cooldown, nowSeconds) == 0;
    }
}
