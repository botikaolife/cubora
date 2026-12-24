package com.mcserver.discordbot.game.twist;

import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Mob;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDeathEvent;

/** Creatures blow up when a player kills them. */
final class BoomTwist extends Twist {

    static final Info INFO = Info.of("exploding-mobs", "Exploding mobs", "Every creature you kill explodes a second later. Run.", "TNT", BoomTwist::new);

    private static final float POWER = 2.5f;
    private static final int FUSE = 15;

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent e) {
        if (!(e.getEntity() instanceof Mob) || e.getEntity() instanceof EnderDragon || e.getEntity().getKiller() == null) return;
        Location at = e.getEntity().getLocation();
        World world = at.getWorld();
        world.playSound(at, org.bukkit.Sound.ENTITY_CREEPER_PRIMED, 1, 1);
        // Blocks break only where creepers may break them too.
        stage.later(FUSE, () -> world.createExplosion(at, POWER, false, Boolean.TRUE.equals(world.getGameRuleValue(GameRule.MOB_GRIEFING))));
    }
}
