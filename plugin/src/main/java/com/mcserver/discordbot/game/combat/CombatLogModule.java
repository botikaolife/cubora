package com.mcserver.discordbot.game.combat;

import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The {@code combatlog} module: whoever leaves in the middle of a fight between players dies there, and nobody can
 * teleport out of one.
 */
public final class CombatLogModule implements Listener {

    public static final String BYPASS = "cubora.combatlog.bypass";

    private final SettingsService settings;
    private final Map<UUID, Long> until = new HashMap<>();
    private Predicate<Player> exempt = p -> false;

    public CombatLogModule(SettingsService settings) {
        this.settings = settings;
    }

    /** Hits between these players are a game: they start no fight. */
    public void exempt(Predicate<Player> rule) {
        exempt = rule;
    }

    public boolean fighting(Player player) {
        Long end = until.get(player.getUniqueId());
        return end != null && end > System.currentTimeMillis();
    }

    public void stop() {
        until.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        Player attacker = attacker(event.getDamager());
        if (attacker == null || attacker == victim || exempt.test(victim) || exempt.test(attacker)) return;
        tag(victim);
        tag(attacker);
    }

    private void tag(Player p) {
        if (p.hasPermission(BYPASS)) return;
        long seconds = settings.getInt("combatlog.seconds");
        if (!fighting(p)) Msg.info(p, "You are in a fight for " + seconds + " seconds. Don't leave.");
        until.put(p.getUniqueId(), System.currentTimeMillis() + seconds * 1000);
    }

    private static Player attacker(Entity damager) {
        if (damager instanceof Player p) return p;
        return damager instanceof Projectile shot && shot.getShooter() instanceof Player p ? p : null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (event.getCause() != PlayerTeleportEvent.TeleportCause.PLUGIN && event.getCause() != PlayerTeleportEvent.TeleportCause.COMMAND) return;
        Player p = event.getPlayer();
        if (p.isDead() || !fighting(p)) return;
        event.setCancelled(true);
        Msg.err(p, "You can't teleport during a fight.");
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        until.remove(event.getEntity().getUniqueId());
    }

    /** First of all, so that lives and hearts still know about the fight when the death reaches them. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        boolean fought = fighting(p);
        until.remove(p.getUniqueId());
        // Only leaving by choice counts: kicks, time-outs and errors are not the player's doing.
        if (!fought || p.isDead() || exempt.test(p) || event.getReason() != PlayerQuitEvent.QuitReason.DISCONNECTED) return;
        p.setHealth(0);
    }
}
