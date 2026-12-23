package com.mcserver.discordbot.game.mode;

import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.event.world.StructureGrowEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Land protection shared by plots, islands and factions. A subclass says who may build and use where, and which
 * region a block belongs to; this class turns that into event handling, including the ways around it: buckets,
 * pistons, flowing liquids, growing trees, explosions, paintings, armour stands and animals. Main thread only.
 */
public abstract class LandGuard implements Listener {

    private final Map<UUID, Long> lastWarning = new HashMap<>();

    /** False when this module has nothing to say about a world. */
    protected abstract boolean covers(World world);

    /** Something equal for blocks of the same region, or null outside any region. */
    protected abstract Object region(World world, int x, int z);

    protected abstract boolean mayBuild(Player player, Location at);

    /** Doors, buttons, containers and entities. */
    protected abstract boolean mayUse(Player player, Location at);

    protected abstract String refusal(Player player, Location at);

    /** May blocks be moved or liquid flow from one place to another? By default only not into someone's region. */
    protected boolean spreads(Object from, Object to) {
        return to == null || Objects.equals(from, to);
    }

    protected boolean explosionsBreak(Location at) {
        return false;
    }

    protected boolean mayFight(Player attacker, Player victim) {
        return true;
    }

    private void refuse(Cancellable event, Player player, Location at) {
        event.setCancelled(true);
        warn(player, at);
    }

    private void warn(Player player, Location at) {
        long now = System.currentTimeMillis();
        Long last = lastWarning.put(player.getUniqueId(), now);
        if (last != null && now - last < 2000) {
            lastWarning.put(player.getUniqueId(), last);
            return;
        }
        Msg.err(player, refusal(player, at));
    }

    private void build(Cancellable event, Player player, Location at) {
        if (covers(at.getWorld()) && !mayBuild(player, at)) refuse(event, player, at);
    }

    private Object region(Block b) {
        return region(b.getWorld(), b.getX(), b.getZ());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        build(e, e.getPlayer(), e.getBlock().getLocation());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        build(e, e.getPlayer(), e.getBlock().getLocation());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent e) {
        build(e, e.getPlayer(), e.getBlock().getLocation());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) {
        build(e, e.getPlayer(), e.getBlock().getLocation());
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (b == null || !covers(b.getWorld()) || e.getAction() == Action.LEFT_CLICK_BLOCK) return;
        if (e.useInteractedBlock() == Event.Result.DENY && e.useItemInHand() == Event.Result.DENY) return; // nothing happens anyway, for example at a chest shop
        Player p = e.getPlayer();
        Location at = b.getLocation();
        if (!mayUse(p, at)) {
            e.setUseInteractedBlock(Event.Result.DENY);
            if (e.getAction() == Action.RIGHT_CLICK_BLOCK && b.getType().isInteractable()) warn(p, at);
        }
        // Spawn eggs, boats, armour stands, bone meal, hoes: the item acts on the land, so it needs build rights. Food does not.
        if (e.getItem() != null && !e.getItem().getType().isEdible() && !mayBuild(p, b.getRelative(e.getBlockFace()).getLocation())) {
            e.setUseItemInHand(Event.Result.DENY);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityUse(PlayerInteractEntityEvent e) {
        Location at = e.getRightClicked().getLocation();
        if (!(e.getRightClicked() instanceof Player) && covers(at.getWorld()) && !mayUse(e.getPlayer(), at)) refuse(e, e.getPlayer(), at);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onArmourStand(PlayerArmorStandManipulateEvent e) {
        build(e, e.getPlayer(), e.getRightClicked().getLocation());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHangingPlace(HangingPlaceEvent e) {
        if (e.getPlayer() != null) build(e, e.getPlayer(), e.getEntity().getLocation());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakByEntityEvent e) {
        Player p = player(e.getRemover());
        if (p != null) build(e, p, e.getEntity().getLocation());
        else if (covers(e.getEntity().getWorld()) && region(e.getEntity().getLocation().getBlock()) != null) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onVehicle(VehicleDestroyEvent e) {
        Player p = player(e.getAttacker());
        if (p != null) build(e, p, e.getVehicle().getLocation());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        Player attacker = player(e.getDamager());
        if (attacker == null || attacker == e.getEntity() || !covers(e.getEntity().getWorld())) return;
        if (e.getEntity() instanceof Player victim) {
            if (!mayFight(attacker, victim)) e.setCancelled(true);
        } else if (!(e.getEntity() instanceof org.bukkit.entity.Enemy)) {
            build(e, attacker, e.getEntity().getLocation());
        }
    }

    private static Player player(Entity by) {
        if (by instanceof Player p) return p;
        return by instanceof Projectile shot && shot.getShooter() instanceof Player p ? p : null;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(this::safeFromExplosion);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(this::safeFromExplosion);
    }

    private boolean safeFromExplosion(Block b) {
        return covers(b.getWorld()) && !explosionsBreak(b.getLocation());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPush(BlockPistonExtendEvent e) {
        piston(e, e.getBlock(), e.getBlocks(), e.getDirection());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPull(BlockPistonRetractEvent e) {
        piston(e, e.getBlock(), e.getBlocks(), e.getDirection());
    }

    private void piston(Cancellable e, Block piston, List<Block> moved, org.bukkit.block.BlockFace direction) {
        if (!covers(piston.getWorld())) return;
        Object home = region(piston);
        for (Block b : moved) {
            if (!spreads(home, region(b)) || !spreads(home, region(b.getRelative(direction)))) {
                e.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFlow(BlockFromToEvent e) {
        if (covers(e.getBlock().getWorld()) && !spreads(region(e.getBlock()), region(e.getToBlock()))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onGrow(StructureGrowEvent e) {
        if (!covers(e.getWorld())) return;
        Object home = region(e.getLocation().getBlock());
        e.getBlocks().removeIf(s -> !spreads(home, region(s.getWorld(), s.getX(), s.getZ())));
    }

    /** Endermen, withers, sheep. Falling sand and players are handled elsewhere. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onMobChange(EntityChangeBlockEvent e) {
        if (e.getEntity() instanceof FallingBlock || e.getEntity() instanceof org.bukkit.entity.Villager) return;
        if (e.getEntity() instanceof Player p) build(e, p, e.getBlock().getLocation());
        else if (e.getEntity() instanceof org.bukkit.entity.Enemy && covers(e.getBlock().getWorld()) && region(e.getBlock()) != null) e.setCancelled(true);
    }

    protected void forgetWarnings() {
        lastWarning.clear();
    }
}
