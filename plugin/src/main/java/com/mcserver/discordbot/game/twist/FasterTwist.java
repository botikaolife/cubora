package com.mcserver.discordbot.game.twist;

import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Everyone gets faster and faster. */
final class FasterTwist extends Twist {

    static final Info INFO = Info.of("faster", "Faster every minute", "Every minute you run faster and jump higher. Dying makes you slow again.", "SUGAR", FasterTwist::new)
            .how("After 15 minutes you are at your fastest. The faster you are, the further you can fall.");

    private static final int MOST = 15;
    private static final double SPEED = 0.15;
    private static final double JUMP = 0.06;

    private final Map<UUID, Integer> seconds = new HashMap<>();

    /** How many steps faster somebody is after so many seconds. */
    static int steps(int seconds) {
        return Math.min(MOST, seconds / 60);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        seconds.remove(e.getEntity().getUniqueId());
    }

    @Override
    protected void second() {
        for (Player p : stage.everyone()) {
            if (p.getGameMode() == GameMode.SPECTATOR || p.isDead()) continue;
            int now = seconds.merge(p.getUniqueId(), 1, Integer::sum);
            int steps = steps(now);
            Boosts.times(p, "movement_speed", steps * SPEED);
            Boosts.times(p, "jump_strength", steps * JUMP);
            Boosts.plus(p, "safe_fall_distance", steps);
            if (now % 60 == 0 && now <= MOST * 60) stage.hint(p, "§bFaster! Level " + steps + " of " + MOST);
        }
    }

    @Override
    protected void leave(Player p) {
        Boosts.clear(p);
    }
}
