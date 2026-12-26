package com.mcserver.discordbot.game.combat;

import com.mcserver.discordbot.compat.ServerCompat;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The {@code oldcombat} module: fighting as in Minecraft 1.8. A weapon is ready again at once, so whoever clicks faster
 * hits more often. It can be on in one world and off in another. The faster arm is never written to the player's file.
 * Main thread only.
 */
public final class OldCombatModule implements Listener {

    private static final NamespacedKey KEY = new NamespacedKey("cubora", "oldcombat");
    private static final UUID ID = UUID.nameUUIDFromBytes("cubora:oldcombat".getBytes(StandardCharsets.UTF_8));
    /** Minecraft allows 1024 at most, and 4 is usual. */
    private static final double FASTER = 1000;

    private final Plugin plugin;
    private final SettingsService settings;
    private final Predicate<String> off;
    private BukkitTask clock;

    /** @param off whether this module is off in the world with this name */
    public OldCombatModule(Plugin plugin, SettingsService settings, Predicate<String> off) {
        this.plugin = plugin;
        this.settings = settings;
        this.off = off;
    }

    public void start() {
        clock = Bukkit.getScheduler().runTaskTimer(plugin, () -> Bukkit.getOnlinePlayers().forEach(this::arm), 1, 20);
    }

    public void stop() {
        if (clock != null) clock.cancel();
        clock = null;
        Bukkit.getOnlinePlayers().forEach(OldCombatModule::usual);
    }

    private static AttributeInstance speed(Player p) {
        Attribute speed = ServerCompat.attribute("attack_speed");
        return speed == null ? null : p.getAttribute(speed);
    }

    /** Also again and again: a player who respawns has a new body, and a world can be switched at any time. */
    private void arm(Player p) {
        if (off.test(p.getWorld().getName())) {
            usual(p);
            return;
        }
        AttributeInstance speed = speed(p);
        if (speed == null || speed.getValue() >= FASTER) return;
        ServerCompat.removeModifier(speed, KEY);
        speed.addTransientModifier(ServerCompat.addition(KEY, ID, FASTER));
    }

    private static void usual(Player p) {
        AttributeInstance speed = speed(p);
        if (speed != null) ServerCompat.removeModifier(speed, KEY);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        arm(e.getPlayer());
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        arm(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        usual(e.getPlayer());
    }

    /** Before others look at the damage. The world gate keeps this away from worlds where the module is off. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p)) return;
        if (e.getCause() == EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK) {
            if (!settings.getBoolean("oldcombat.sweeping")) e.setCancelled(true);
        } else if (e.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK && settings.getBoolean("oldcombat.damage")) {
            e.setDamage(e.getDamage() * OldCombatRules.times(p.getInventory().getItemInMainHand().getType().name()));
        }
    }
}
