package com.mcserver.discordbot.game.login;

import io.papermc.paper.event.player.PlayerPickItemEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerEditBookEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;

/** Until someone has logged in they do nothing, and nothing happens to them. */
final class Waiting implements Listener {

    private static void hold(Cancellable e, Entity who) {
        if (who instanceof Player p && LoginModule.waiting(p)) e.setCancelled(true);
    }

    /** Looking around and falling to the ground are fine; hanging in the air would count as flying. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onMove(PlayerMoveEvent e) {
        if (e instanceof PlayerTeleportEvent || !LoginModule.waiting(e.getPlayer())) return;
        Location from = e.getFrom();
        Location to = e.getTo();
        if (from.getX() == to.getX() && from.getZ() == to.getZ() && to.getY() <= from.getY()) return;
        Location stay = from.clone();
        stay.setY(Math.min(from.getY(), to.getY()));
        stay.setYaw(to.getYaw());
        stay.setPitch(to.getPitch());
        e.setTo(stay);
    }

    /** Other features may bring them to the lobby; their own ways of getting somewhere have to wait. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onTeleport(PlayerTeleportEvent e) {
        switch (e.getCause()) {
            case PLUGIN, UNKNOWN -> { }
            default -> hold(e, e.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPortal(PlayerPortalEvent e) { hold(e, e.getPlayer()); }

    /** Operators can change their mode with a key, without a command. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onMode(PlayerGameModeChangeEvent e) {
        if (e.getCause() == PlayerGameModeChangeEvent.Cause.COMMAND) hold(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHurt(EntityDamageEvent e) {
        hold(e, e.getEntity());
        if (!(e instanceof EntityDamageByEntityEvent by)) return;
        hold(e, by.getDamager());
        if (by.getDamager() instanceof Projectile shot && shot.getShooter() instanceof Player p) hold(e, p);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAttack(PrePlayerAttackEntityEvent e) { hold(e, e.getPlayer()); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onShoot(ProjectileLaunchEvent e) {
        if (e.getEntity().getShooter() instanceof Player p) hold(e, p);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onTarget(EntityTargetLivingEntityEvent e) { hold(e, e.getTarget()); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHunger(FoodLevelChangeEvent e) { hold(e, e.getEntity()); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUse(PlayerInteractEvent e) { hold(e, e.getPlayer()); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUseEntity(PlayerInteractEntityEvent e) { hold(e, e.getPlayer()); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUseAt(PlayerInteractAtEntityEvent e) { hold(e, e.getPlayer()); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onArmourStand(PlayerArmorStandManipulateEvent e) { hold(e, e.getPlayer()); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent e) { hold(e, e.getPlayer()); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent e) { hold(e, e.getPlayer()); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSign(SignChangeEvent e) { hold(e, e.getPlayer()); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBook(PlayerEditBookEvent e) { hold(e, e.getPlayer()); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPick(PlayerPickItemEvent e) { hold(e, e.getPlayer()); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSwap(PlayerSwapHandItemsEvent e) { hold(e, e.getPlayer()); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent e) { hold(e, e.getPlayer()); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPickup(EntityPickupItemEvent e) { hold(e, e.getEntity()); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) { hold(e, e.getWhoClicked()); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent e) { hold(e, e.getWhoClicked()); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onOpen(InventoryOpenEvent e) { hold(e, e.getPlayer()); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onRide(VehicleEnterEvent e) { hold(e, e.getEntered()); }
}
