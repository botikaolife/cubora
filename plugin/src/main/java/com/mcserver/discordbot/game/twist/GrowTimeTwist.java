package com.mcserver.discordbot.game.twist;

import com.mcserver.discordbot.compat.ServerCompat;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Everybody gets bigger with every minute they live. */
final class GrowTimeTwist extends Twist {

    static final Info INFO = Info.of("grow-minutes", "Bigger every minute", "Every minute you get bigger, up to ten times. Dying makes you small again.", "RED_MUSHROOM_BLOCK", GrowTimeTwist::new)
            .how("Do what needs small spaces first: soon you don't fit into a cave any more.", "You reach further and step over whole blocks as you grow.")
            .needs("1.20.5", () -> ServerCompat.attribute("scale") != null);

    private static final double STEP = 0.5;
    private static final double MOST = 9;

    private final Map<UUID, Integer> lived = new HashMap<>();

    /** How much is added to the usual size of 1. */
    static double extra(int seconds) {
        return Math.min(MOST, seconds / 60 * STEP);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        lived.remove(e.getEntity().getUniqueId());
    }

    @Override
    protected void second() {
        for (Player p : stage.players()) {
            int seconds = lived.merge(p.getUniqueId(), 1, Integer::sum);
            if (seconds % 60 == 0 && extra(seconds) > extra(seconds - 1)) stage.hint(p, "§aYou grow!");
        }
        for (Player p : stage.everyone()) {
            if (p.getGameMode() == GameMode.SPECTATOR) continue;
            double extra = extra(lived.getOrDefault(p.getUniqueId(), 0));
            Boosts.times(p, "scale", extra);
            Boosts.times(p, "block_interaction_range", extra);
            Boosts.times(p, "entity_interaction_range", extra);
            Boosts.plus(p, "step_height", extra);
            Boosts.plus(p, "safe_fall_distance", extra * 2);
        }
    }

    @Override
    protected void leave(Player p) {
        Boosts.clear(p);
    }
}
