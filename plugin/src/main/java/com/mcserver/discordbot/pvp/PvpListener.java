package com.mcserver.discordbot.pvp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.EntityCombustByEntityEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;

import java.util.Collection;

/**
 * Stops player-vs-player harm when either side has PvP turned off.
 *
 * Covered: melee, projectiles (arrows, tridents, snowballs...), setting another player on fire
 * (fire aspect, flame arrows), harmful splash potions and harmful lingering potion clouds.
 * Not covered: lava or fire a player places, TNT, and pets/mobs a player sends after someone.
 *
 * The attacker is told on the action bar (or in chat when {@code pvp.action-bar} is off).
 */
public class PvpListener implements Listener {

    private final PvpStore store;
    private final PvpCooldown cooldown;
    private final boolean actionBar;

    public PvpListener(PvpStore store) {
        this(store, null, true);
    }

    public PvpListener(PvpStore store, PvpCooldown cooldown, boolean actionBar) {
        this.store = store;
        this.cooldown = cooldown;
        this.actionBar = actionBar;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        store.loadAsync(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        store.unload(event.getPlayer().getUniqueId());
        if (cooldown != null) cooldown.forget(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        Player attacker = resolveAttacker(event.getDamager());
        if (attacker == null || attacker.getUniqueId().equals(victim.getUniqueId())) return;
        if (!blocks(attacker, victim)) return;

        event.setCancelled(true);
        warn(attacker, victim);
    }

    /** Fire aspect and flame arrows set the victim alight in a separate event from the damage. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCombust(EntityCombustByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        Player attacker = resolveAttacker(event.getCombuster());
        if (attacker == null || attacker.getUniqueId().equals(victim.getUniqueId())) return;
        if (!blocks(attacker, victim)) return;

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
            if (!(target instanceof Player victim) || victim.getUniqueId().equals(thrower.getUniqueId())) continue;
            if (!blocks(thrower, victim)) continue;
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

        event.getAffectedEntities().removeIf(target -> target instanceof Player victim
                && !victim.getUniqueId().equals(thrower.getUniqueId())
                && blocks(thrower, victim));
    }

    private boolean blocks(Player attacker, Player victim) {
        return PvpRules.blocksHit(store.isEnabled(attacker.getUniqueId()), store.isEnabled(victim.getUniqueId()));
    }

    private void warn(Player attacker, Player victim) {
        boolean attackerOff = !store.isEnabled(attacker.getUniqueId());
        Component text = attackerOff
                ? Component.text("You have PvP turned off. Use /pvp on to fight other players.", NamedTextColor.RED)
                : Component.text(victim.getName() + " has PvP turned off.", NamedTextColor.RED);
        if (actionBar) {
            attacker.sendActionBar(text);
        } else {
            attacker.sendMessage(text);
        }
    }

    private static boolean anyHarmful(Collection<PotionEffect> effects) {
        for (PotionEffect effect : effects) {
            if (isHarmful(effect.getType())) return true;
        }
        return false;
    }

    @SuppressWarnings("deprecation") // PotionEffectType#getName is the one spelling stable across 1.20.x
    private static boolean isHarmful(PotionEffectType type) {
        return type != null && PvpRules.isHarmfulEffect(type.getName());
    }

    @SuppressWarnings("deprecation") // base potion data is how 1.20.4 exposes the cloud's main effect
    private static boolean cloudIsHarmful(AreaEffectCloud cloud) {
        if (anyHarmful(cloud.getCustomEffects())) return true;
        PotionEffectType base = cloud.getBasePotionData().getType().getEffectType();
        return isHarmful(base);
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
