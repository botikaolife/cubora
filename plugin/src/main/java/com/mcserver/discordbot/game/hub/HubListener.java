package com.mcserver.discordbot.game.hub;

import com.mcserver.discordbot.game.mode.ModeWorlds;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.EntityBlockFormEvent;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

/** Clicks on figures, the parkour plate, and what can't happen to players at the hub. */
final class HubListener implements Listener {

    private final HubModule hub;

    HubListener(HubModule hub) {
        this.hub = hub;
    }

    /** First of all listeners, so no land protection answers for a figure. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(PlayerInteractEntityEvent e) {
        String key = hub.figures().keyOf(e.getRightClicked());
        if (key == null) return;
        e.setCancelled(true);
        hub.click(e.getPlayer(), key);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClickAt(PlayerInteractAtEntityEvent e) {
        String key = hub.figures().keyOf(e.getRightClicked());
        if (key == null) return;
        e.setCancelled(true);
        hub.click(e.getPlayer(), key);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onArmourStand(PlayerArmorStandManipulateEvent e) {
        if (hub.figures().keyOf(e.getRightClicked()) != null) e.setCancelled(true);
    }

    /** A left click. Figures can't be hurt, so there is no damage event for it. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onHit(PrePlayerAttackEntityEvent e) {
        String key = hub.figures().keyOf(e.getAttacked());
        if (key == null) return;
        e.setCancelled(true);
        hub.click(e.getPlayer(), key);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent e) {
        Entity hurt = e.getEntity();
        String key = hub.figures().keyOf(hurt);
        if (key != null) {
            e.setCancelled(true);
        } else if (hurt instanceof Player p && hub.safe(p)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBurn(EntityCombustEvent e) {
        if (hub.figures().keyOf(e.getEntity()) != null || e.getEntity() instanceof Player p && hub.safe(p)) e.setCancelled(true);
    }

    /** A snow golem that looks around leaves no snow. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onTrail(EntityBlockFormEvent e) {
        if (hub.figures().keyOf(e.getEntity()) != null) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHunger(FoodLevelChangeEvent e) {
        if (e.getEntity() instanceof Player p && e.getFoodLevel() < p.getFoodLevel() && hub.safe(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlate(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (e.getAction() != Action.PHYSICAL || b == null) return;
        if (hub.isPlate(b.getLocation())) hub.plate(e.getPlayer());
        else if (b.getType() == Material.HEAVY_WEIGHTED_PRESSURE_PLATE && b.getRelative(0, -1, 0).getType() == Material.EMERALD_BLOCK) hub.launchPad(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        if (e.getTo() == null || e.getFrom().getWorld().equals(e.getTo().getWorld())) return;
        if (e.getTo().getWorld().getName().equals(ModeWorlds.hub()) || hub.atHub(e.getTo())) hub.remember(e.getPlayer(), e.getFrom());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        hub.joined(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        hub.gone(e.getPlayer());
    }
}
