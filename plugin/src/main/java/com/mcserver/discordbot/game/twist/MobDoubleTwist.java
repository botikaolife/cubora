package com.mcserver.discordbot.game.twist;

import org.bukkit.Location;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDeathEvent;

import java.util.EnumMap;
import java.util.Map;

/** The more of a creature you kill, the more of it come back. */
final class MobDoubleTwist extends Twist {

    static final Info INFO = Info.of("mob-double", "Mobs double", "Every creature you kill comes back twice, then four times, then eight times.", "ZOMBIE_HEAD", MobDoubleTwist::new)
            .how("Every kind counts by itself: the second cow is four cows, the second creeper four creepers.", "More than eight never come at once. Think twice before you hit a creeper.");

    private static final int MOST = 8;
    private static final int MOST_NEAR = 40;

    private final Map<EntityType, Integer> killed = new EnumMap<>(EntityType.class);

    /** How many come back after so many kills of a kind. */
    static int back(int kills) {
        return kills >= 3 ? MOST : 1 << Math.max(0, kills);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent e) {
        LivingEntity dead = e.getEntity();
        Player by = dead.getKiller();
        EntityType type = dead.getType();
        if (by == null || !stage.plays(by) || !(dead instanceof Mob) || type == EntityType.ENDER_DRAGON || type == EntityType.WITHER) return;
        int come = back(killed.merge(type, 1, Integer::sum));
        Location at = dead.getLocation();
        stage.later(20, () -> {
            int near = at.getWorld().getNearbyEntitiesByType(Mob.class, at, 32).size();
            for (int i = 0; i < come && near + i < MOST_NEAR; i++) at.getWorld().spawnEntity(at, type);
        });
        stage.hint(by, "§c" + come + "x " + type.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '));
    }
}
