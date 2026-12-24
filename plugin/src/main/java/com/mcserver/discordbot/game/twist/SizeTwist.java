package com.mcserver.discordbot.game.twist;

import com.mcserver.discordbot.compat.ServerCompat;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.entity.EntityDamageEvent;

/** Everyone is many times smaller or bigger. A giant also reaches, steps and falls further, or nothing could be played. */
final class SizeTwist extends Twist {

    static final Info TINY = Info.of("tiny", "Tiny players", "Everyone is ten times smaller. Grass is a jungle now.", "WHEAT_SEEDS",
            () -> new SizeTwist(false)).needs("1.20.5", SizeTwist::exists);
    static final Info GIANT = Info.of("giant", "Giant players", "Everyone is ten times bigger. Caves are off limits.", "IRON_BLOCK",
            () -> new SizeTwist(true)).needs("1.20.5", SizeTwist::exists);

    private static final double MOST_STEP = 5;
    private static final double GIANT_SPEED = 1.5;
    private static final double GIANT_JUMP = 1;
    private static final double TINY_SPEED = -0.4;

    private final boolean giant;

    private SizeTwist(boolean giant) {
        this.giant = giant;
    }

    private static boolean exists() {
        return ServerCompat.attribute("scale") != null;
    }

    @Override
    protected void second() { // not only on entering: a player who respawns is a new body
        for (Player p : stage.everyone()) if (p.getGameMode() != GameMode.SPECTATOR) resize(p);
    }

    private void resize(Player p) {
        int times = stage.number(giant ? "giant-times" : "tiny-times");
        if (!giant) {
            Boosts.times(p, "scale", 1.0 / times - 1);
            Boosts.times(p, "movement_speed", TINY_SPEED);
            return;
        }
        Boosts.times(p, "scale", times - 1);
        Boosts.times(p, "block_interaction_range", times - 1);
        Boosts.times(p, "entity_interaction_range", times - 1);
        Boosts.times(p, "safe_fall_distance", times - 1);
        Boosts.times(p, "movement_speed", GIANT_SPEED);
        Boosts.times(p, "jump_strength", GIANT_JUMP);
        Boosts.plus(p, "step_height", Math.min(MOST_STEP, times / 2.0));
    }

    /** A head inside a hill or a treetop is no reason to die. */
    @EventHandler(ignoreCancelled = true)
    public void onStuck(EntityDamageEvent e) {
        if (giant && e.getEntity() instanceof Player && e.getCause() == EntityDamageEvent.DamageCause.SUFFOCATION) e.setCancelled(true);
    }

    @Override
    protected void leave(Player p) {
        Boosts.clear(p);
    }
}
