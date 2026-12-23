package com.mcserver.discordbot.game.chestshop;

import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.DoubleChest;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.List;

/** Clicks on shops, and everything that would open, empty or break one. */
final class ShopListener implements Listener {

    private final ChestShopsModule shops;

    ShopListener(ChestShopsModule shops) {
        this.shops = shops;
    }

    /**
     * First of all, also when something already said no: a customer may use a shop on land where they may not open
     * chests, because they never open this one. Later handlers see that the click is dealt with.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (b == null || e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ShopBook.Shop s = shops.at(b);
        if (s == null) {
            if (b.getType().name().endsWith("WALL_SIGN") && shops.leftover(b)) {
                b.setType(org.bukkit.Material.AIR);
                e.setCancelled(true);
            }
            return;
        }
        if (s.id() < 0) {
            e.setCancelled(true); // is being made right now
            return;
        }
        if (e.getHand() == org.bukkit.inventory.EquipmentSlot.OFF_HAND ? shops.isSign(s, b) || !s.owner().equals(e.getPlayer().getUniqueId()) : shops.clicked(e.getPlayer(), b, s)) {
            e.setUseInteractedBlock(Event.Result.DENY);
            e.setUseItemInHand(Event.Result.DENY);
        }
    }

    // ---- breaking and building

    private boolean belongs(Block b) {
        return !shops.none() && shops.at(b) != null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        ShopBook.Shop s = shops.none() ? null : shops.at(e.getBlock());
        if (s == null || s.id() > 0 && shops.mayManage(e.getPlayer(), s)) return;
        e.setCancelled(true);
        Msg.err(e.getPlayer(), "This is the shop of " + s.ownerName() + ".");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBroken(BlockBreakEvent e) {
        ShopBook.Shop s = shops.none() ? null : shops.at(e.getBlock());
        // The half of a double chest without the sign may go: the shop stays.
        if (s == null || !shops.isSign(s, e.getBlock()) && !s.chest().equals(ChestShopsModule.spot(e.getBlock()))) return;
        shops.close(s, s.owner().equals(e.getPlayer().getUniqueId()) ? null : e.getPlayer().getName());
        Msg.info(e.getPlayer(), "The shop is closed.");
    }

    /** A chest placed next to a shop would become part of it, and its owner could take everything out. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (shops.none() || !ChestShopsModule.isChest(e.getBlock().getType())) return;
        ShopBook.Shop s = shops.at(e.getBlock());
        if (s == null || s.owner().equals(e.getPlayer().getUniqueId())) return;
        e.setCancelled(true);
        Msg.err(e.getPlayer(), "That would join the shop of " + s.ownerName() + ". Sneak while placing it.");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        if (!shops.none()) e.blockList().removeIf(this::belongs);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplode(BlockExplodeEvent e) {
        if (!shops.none()) e.blockList().removeIf(this::belongs);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        if (belongs(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChange(EntityChangeBlockEvent e) {
        if (belongs(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExtend(BlockPistonExtendEvent e) {
        push(e, e.getBlocks(), e.getDirection());
        if (belongs(e.getBlock().getRelative(e.getDirection()))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onRetract(BlockPistonRetractEvent e) {
        push(e, e.getBlocks(), e.getDirection());
    }

    private void push(Cancellable e, List<Block> blocks, BlockFace way) {
        if (shops.none()) return;
        for (Block b : blocks) if (belongs(b) || belongs(b.getRelative(way))) e.setCancelled(true);
    }

    // ---- hoppers

    /** Nothing takes items out by itself: a hopper under the chest would empty a shop for free. Filling it is fine. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onMove(InventoryMoveItemEvent e) {
        Inventory from = e.getSource();
        if (shops.none() || from.getType() != InventoryType.CHEST && from.getType() != InventoryType.BARREL) return;
        InventoryHolder holder = from.getHolder(false);
        if (holder instanceof DoubleChest d) holder = d.getLeftSide(false);
        if (holder instanceof BlockState b && b.isPlaced() && belongs(b.getBlock())) e.setCancelled(true);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        shops.joined(e);
    }
}
