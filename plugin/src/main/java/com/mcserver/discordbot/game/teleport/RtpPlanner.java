package com.mcserver.discordbot.game.teleport;

import java.util.random.RandomGenerator;

/** Picks random x/z columns for /rtp. No Bukkit types, so it is unit tested. */
public final class RtpPlanner {

    public record Point(int x, int z) { }

    /** Blocks kept between a pick and the world border, so nobody lands in the border's damage buffer. */
    public static final int BORDER_MARGIN = 2;

    private RtpPlanner() { }

    public static int minRadius(int configuredMin) {
        return Math.max(0, configuredMin);
    }

    public static int maxRadius(int configuredMin, int configuredMax) {
        return Math.max(minRadius(configuredMin) + 1, configuredMax);
    }

    /**
     * A uniformly distributed point in the ring {@code min <= distance < max} around ({@code cx}, {@code cz}) that is
     * inside the square world border (centre {@code bx}/{@code bz}, side {@code borderSize}). Tries up to
     * {@code tries} times and returns null when the ring is (almost) entirely outside the border.
     */
    public static Point pick(RandomGenerator random, int min, int max, double cx, double cz,
                             double bx, double bz, double borderSize, int tries) {
        int lo = minRadius(min);
        int hi = maxRadius(min, max);
        double half = borderSize / 2.0 - BORDER_MARGIN;
        for (int i = 0; i < Math.max(1, tries); i++) {
            double angle = random.nextDouble() * Math.PI * 2;
            // sqrt of a uniform number in [lo^2, hi^2) spreads points evenly over the ring's area
            double lo2 = (double) lo * lo;
            double hi2 = (double) hi * hi;
            double radius = Math.sqrt(lo2 + random.nextDouble() * (hi2 - lo2));
            int x = (int) Math.floor(cx + Math.cos(angle) * radius);
            int z = (int) Math.floor(cz + Math.sin(angle) * radius);
            if (Math.abs(x + 0.5 - bx) <= half && Math.abs(z + 0.5 - bz) <= half) return new Point(x, z);
        }
        return null;
    }
}
