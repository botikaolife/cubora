package com.mcserver.discordbot.game.blocklog;

/** Pure rollback decisions, unit tested without a server. */
public final class RollbackRules {

    /** What a rollback does to one logged change. */
    public enum Step { RESTORE, REMOVE, SKIP }

    public static final int MAX_CHANGES = 5_000;
    public static final long CONFIRM_SECONDS = 60;
    public static final int MAX_RADIUS = 256;

    private RollbackRules() { }

    /**
     * A broken block comes back only where there is now air; a placed block is removed only if it is still the same
     * material. Anything else changed since, so it is left alone (never overwriting someone else's later work).
     *
     * @param loggedMaterial  the material named in the log ({@code minecraft:stone[...]} reduced to {@code stone})
     * @param currentMaterial the material there now, same form
     */
    public static Step step(String action, String loggedMaterial, String currentMaterial, boolean currentIsAir) {
        if ("BREAK".equals(action)) return currentIsAir ? Step.RESTORE : Step.SKIP;
        if ("PLACE".equals(action)) return loggedMaterial.equalsIgnoreCase(currentMaterial) ? Step.REMOVE : Step.SKIP;
        return Step.SKIP;
    }

    /** {@code minecraft:oak_stairs[facing=north]} to {@code oak_stairs}. */
    public static String material(String blockData) {
        String s = blockData;
        int bracket = s.indexOf('[');
        if (bracket >= 0) s = s.substring(0, bracket);
        int colon = s.indexOf(':');
        if (colon >= 0) s = s.substring(colon + 1);
        return s;
    }

    /** Inside a square radius on x and z around a point (radius below 0 = anywhere). */
    public static boolean within(int x, int z, int cx, int cz, int radius) {
        return radius < 0 || (Math.abs(x - cx) <= radius && Math.abs(z - cz) <= radius);
    }
}
