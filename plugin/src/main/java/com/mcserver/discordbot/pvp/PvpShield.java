package com.mcserver.discordbot.pvp;

import com.mcserver.discordbot.compat.ServerCompat;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.EntityCombustByEntityEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;

import java.util.Collection;

/**
 * Stops harm from one player to another when {@link #blocks} says so.
 *
 * <p>Covered: melee, projectiles (arrows, tridents, snowballs...), setting another player on fire (fire aspect, flame
 * arrows), harmful splash potions and harmful lingering potion clouds. Not covered: lava or fire a player places, TNT,
 * and pets or mobs a player sends after someone.
 */
public abstract class PvpShield implements Listener {

    /** True when {@code attacker} may not hurt {@code victim}. They are never the same player. */
    protected abstract boolean blocks(Player attacker, Player victim);

    /** Tells the attacker why nothing happened. */
    protected abstract void warn(Player attacker, Player victim);

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        guard(event, event.getEntity(), event.getDamager());
    }

    /** Fire aspect and flame arrows set the victim alight in a separate event from the damage. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCombust(EntityCombustByEntityEvent event) {
        guard(event, event.getEntity(), event.getCombuster());
    }

    private void guard(Cancellable event, Entity target, Entity source) {
        if (!(target instanceof Player victim)) return;
        Player attacker = resolveAttacker(source);
        if (attacker == null || !stops(attacker, victim)) return;
        event.setCancelled(true);
        warn(attacker, victim);
    }

    /** Splash potions: harmful effects are zeroed for protected players; healing and buffs still land. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSplash(PotionSplashEvent event) {
        ThrownPotion potion = event.getPotion();
        Player thrower = shooterOf(potion.getShooter());
        if (thrower == null || !anyHarmful(potion.getEffects())) return;

        for (LivingEntity target : event.getAffectedEntities()) {
            if (!(target instanceof Player victim) || !stops(thrower, victim)) continue;
            event.setIntensity(victim, 0);
            warn(thrower, victim);
        }
    }

    /** Lingering potion clouds apply every few ticks; protected players are simply dropped from each application. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCloud(AreaEffectCloudApplyEvent event) {
        AreaEffectCloud cloud = event.getEntity();
        Player thrower = shooterOf(cloud.getSource());
        if (thrower == null || !cloudIsHarmful(cloud)) return;
        event.getAffectedEntities().removeIf(target -> target instanceof Player victim && stops(thrower, victim));
    }

    private boolean stops(Player attacker, Player victim) {
        return !attacker.getUniqueId().equals(victim.getUniqueId()) && blocks(attacker, victim);
    }

    private static boolean anyHarmful(Collection<PotionEffect> effects) {
        for (PotionEffect effect : effects) {
            if (isHarmful(effect.getType())) return true;
        }
        return false;
    }

    private static boolean isHarmful(PotionEffectType type) {
        return type != null && PvpRules.isHarmfulEffect(type.getKey().getKey());
    }

    private static boolean cloudIsHarmful(AreaEffectCloud cloud) {
        if (anyHarmful(cloud.getCustomEffects())) return true;
        return ServerCompat.baseEffects(cloud).stream().anyMatch(PvpShield::isHarmful);
    }

    private static Player shooterOf(ProjectileSource source) {
        return source instanceof Player player ? player : null;
    }

    private static Player resolveAttacker(Entity damager) {
        if (damager instanceof Player player) return player;
        if (damager instanceof Projectile projectile) return shooterOf(projectile.getShooter());
        return null;
    }
}
