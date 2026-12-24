package com.mcserver.discordbot.game.twist;

import com.mcserver.discordbot.compat.ServerCompat;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Mob;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.CreatureSpawnEvent;

/** New creatures have all sizes. */
final class MixedMobsTwist extends Twist {

    static final Info INFO = Info.of("mixed-mobs", "Big and small mobs", "Every new creature has another size: tiny cows, giant chickens and house-high zombies.", "EGG", MixedMobsTwist::new)
            .needs("1.20.5", () -> ServerCompat.attribute("scale") != null);

    /** How big, compared to normal. */
    private static final double[] SIZES = {0.2, 0.4, 0.7, 1.5, 2.5, 4};

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (!(e.getEntity() instanceof Mob mob) || mob instanceof EnderDragon || e.getSpawnReason() == CreatureSpawnEvent.SpawnReason.CUSTOM) return;
        Boosts.times(mob, "scale", SIZES[stage.chance(SIZES.length)] - 1); // not saved: they are normal again when the chunk comes back
    }
}
