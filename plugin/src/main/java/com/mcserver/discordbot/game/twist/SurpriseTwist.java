package com.mcserver.discordbot.game.twist;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;

import java.util.List;

/** Now and then something jumps out of a block. */
final class SurpriseTwist extends Twist {

    static final Info INFO = Info.of("surprise-mobs", "Surprise in the block", "One block in ten has a creature inside. It can be a chicken or a creeper.", "INFESTED_STONE", SurpriseTwist::new);

    private static final int ONE_IN = 10;
    private static final int MOST_NEAR = 25;
    private static final double NEAR = 24;
    private static final List<EntityType> INSIDE = List.of(EntityType.CHICKEN, EntityType.PIG, EntityType.SHEEP, EntityType.COW, EntityType.RABBIT, EntityType.CAT, EntityType.PARROT,
            EntityType.LLAMA, EntityType.BEE, EntityType.VILLAGER, EntityType.ZOMBIE, EntityType.SKELETON, EntityType.SPIDER, EntityType.CREEPER, EntityType.SILVERFISH, EntityType.SLIME,
            EntityType.WITCH, EntityType.ENDERMAN);

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (!stage.plays(e.getPlayer()) || stage.chance(ONE_IN) != 0) return;
        World world = e.getBlock().getWorld();
        Location at = e.getBlock().getLocation().add(0.5, 0, 0.5);
        int near = 0;
        for (Entity one : world.getNearbyEntities(at, NEAR, NEAR, NEAR)) if (one instanceof Mob) near++;
        if (near < MOST_NEAR) stage.later(1, () -> world.spawnEntity(at, stage.any(INSIDE)));
    }
}
