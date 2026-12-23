package com.mcserver.discordbot.game.hub;

import java.util.Random;
import java.util.function.Predicate;

/**
 * Decides where the next block of the endless parkour goes: always within reach of a normal sprint jump, a little
 * further away the longer the run lasts, and inside a round field in the air around its start. Pure.
 */
public final class JumpCourse {

    public record Cell(int x, int y, int z) { }

    /** The field, measured from the start plate. */
    public static final int RADIUS = 24;
    public static final int LOW = 12;
    public static final int HIGH = 32;
    /** Jumps after which it does not get harder. */
    private static final int HARDEST = 60;
    private static final int TRIES = 80;

    private final Cell middle;
    private final Random random;
    private double heading;

    public JumpCourse(Cell middle, Random random) {
        this.middle = middle;
        this.random = random;
        this.heading = random.nextDouble() * Math.PI * 2;
    }

    /** The furthest distance between the middles of two blocks that a sprint jump covers with room to spare. */
    static double reach(int up) {
        return up > 0 ? 3.7 : up == 0 ? 4.3 : 4.6;
    }

    /** A place to begin, or null when everything is taken. */
    public Cell first(Predicate<Cell> free) {
        for (int i = 0; i < TRIES; i++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double far = 4 + random.nextDouble() * (RADIUS - 8);
            Cell c = new Cell(middle.x() + (int) Math.round(Math.cos(angle) * far), middle.y() + LOW + 3 + random.nextInt(4), middle.z() + (int) Math.round(Math.sin(angle) * far));
            if (free.test(c)) return c;
        }
        return null;
    }

    /** The block after {@code from}, or null when nothing fits. {@code jumps} is how far the player got. */
    public Cell next(Cell from, int jumps, Predicate<Cell> free) {
        double hard = Math.min(1, jumps / (double) HARDEST);
        for (int i = 0; i < TRIES; i++) {
            int up = random.nextInt(3) - 1;
            int height = from.y() - middle.y();
            if (height + up > HIGH) up = -1;
            if (height + up < LOW) up = 1;
            double most = 2.8 + (reach(up) - 2.8) * hard;
            double least = 2 + hard * 0.8;
            // The more tries fail, the wider the turn may be.
            double turn = (random.nextDouble() - 0.5) * Math.PI * (0.7 + i * 0.02);
            double angle = homeward(from) + turn;
            double far = least + random.nextDouble() * (most - least);
            int dx = (int) Math.round(Math.cos(angle) * far);
            int dz = (int) Math.round(Math.sin(angle) * far);
            double d = Math.hypot(dx, dz);
            if (d < 2 || d > most) continue;
            Cell c = new Cell(from.x() + dx, from.y() + up, from.z() + dz);
            if (Math.hypot(c.x() - middle.x(), c.z() - middle.z()) > RADIUS || !free.test(c)) continue;
            heading = Math.atan2(dz, dx);
            return c;
        }
        return null;
    }

    /** The way the run goes on; near the edge of the field it bends back to the middle. */
    private double homeward(Cell from) {
        double x = middle.x() - from.x();
        double z = middle.z() - from.z();
        double pull = Math.max(0, Math.hypot(x, z) / RADIUS - 0.55) * 2.2;
        double home = Math.atan2(z, x);
        return Math.atan2(Math.sin(heading) * (1 - Math.min(1, pull)) + Math.sin(home) * pull, Math.cos(heading) * (1 - Math.min(1, pull)) + Math.cos(home) * pull);
    }
}
