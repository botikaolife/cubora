package com.mcserver.discordbot.game.twist;

import com.mcserver.discordbot.compat.ServerCompat;
import org.bukkit.entity.Player;

/** Gravity grows from that of the moon to a crushing one, and starts again. */
final class GravityTwist extends Twist {

    static final Info INFO = Info.of("gravity", "Rising gravity", "You start light as on the moon. Every minute you get heavier, until it starts again.", "ANVIL", GravityTwist::new)
            .needs("1.20.5", () -> ServerCompat.attribute("gravity") != null);

    private static final int SECONDS = 60;
    /** How strong gravity is, compared to normal. */
    private static final double[] STEPS = {0.3, 0.5, 0.75, 1, 1.5, 2, 3, 4};

    private int clock;

    static double strength(int second) {
        return STEPS[second / SECONDS % STEPS.length];
    }

    @Override
    protected void second() {
        double now = strength(clock);
        if (clock > 0 && strength(clock - 1) != now) stage.tell(now < strength(clock - 1) ? "You feel light again." : "Gravity gets stronger.");
        clock++;
        for (Player p : stage.everyone()) {
            Boosts.times(p, "gravity", now - 1);
            if (now > 1) Boosts.plus(p, "step_height", 0.5); // nobody can jump up a block any more
            else Boosts.plus(p, "step_height", 0);
        }
    }

    @Override
    protected void leave(Player p) {
        Boosts.clear(p);
    }
}
