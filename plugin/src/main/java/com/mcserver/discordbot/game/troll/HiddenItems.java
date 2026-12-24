package com.mcserver.discordbot.game.troll;

import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Logger;

/**
 * The items of the "your things are gone" prank. They never leave the player: in one step they move from the inventory
 * into a note on the player, and both are in the same player file. So whenever the server stops or crashes, the file has
 * either the inventory or the note, never neither.
 *
 * <p>This listener is always on, also with the troll module off, so that a note left by a crash is always given back.
 * Main thread only.
 */
public final class HiddenItems implements Listener {

    private static final NamespacedKey KEY = new NamespacedKey("cubora", "troll_items");

    public static boolean has(Player p) {
        return p.getPersistentDataContainer().has(KEY, PersistentDataType.BYTE_ARRAY);
    }

    /** Takes everything out of sight. False when there is nothing to take, or it could not be noted down. */
    static boolean hide(Player p) {
        if (has(p)) return false;
        p.closeInventory();
        ItemStack[] all = p.getInventory().getContents();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int count = 0;
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            for (int slot = 0; slot < all.length; slot++) {
                if (all[slot] == null || all[slot].getType().isAir()) continue;
                byte[] item = all[slot].serializeAsBytes();
                out.writeInt(slot);
                out.writeInt(item.length);
                out.write(item);
                count++;
            }
        } catch (IOException | RuntimeException e) {
            Logger.getLogger("Cubora").warning("Could not note down the items of " + p.getName() + ": " + e);
            return false;
        }
        if (count == 0) return false;
        p.getPersistentDataContainer().set(KEY, PersistentDataType.BYTE_ARRAY, bytes.toByteArray());
        p.getInventory().clear();
        p.saveData();
        return true;
    }

    private static Map<Integer, ItemStack> noted(Player p) {
        byte[] data = p.getPersistentDataContainer().get(KEY, PersistentDataType.BYTE_ARRAY);
        if (data == null) return null;
        Map<Integer, ItemStack> out = new LinkedHashMap<>();
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
            while (in.available() > 0) {
                int slot = in.readInt();
                byte[] item = new byte[in.readInt()];
                in.readFully(item);
                out.put(slot, ItemStack.deserializeBytes(item));
            }
        } catch (IOException | RuntimeException e) {
            Logger.getLogger("Cubora").severe("The hidden items of " + p.getName() + " could not be read and stay noted on the player: " + e);
            return null;
        }
        return out;
    }

    /** Puts everything back where it was. Safe to call for anyone, at any time. */
    public static void giveBack(Player p) {
        Map<Integer, ItemStack> items = noted(p);
        if (items == null) return;
        PlayerInventory inventory = p.getInventory();
        items.forEach((slot, item) -> {
            ItemStack there = inventory.getItem(slot);
            if (there == null || there.getType().isAir()) {
                inventory.setItem(slot, item);
            } else { // something came into the slot meanwhile: find room, or put it at their feet
                inventory.addItem(item).values().forEach(rest -> p.getWorld().dropItem(p.getLocation(), rest));
            }
        });
        p.getPersistentDataContainer().remove(KEY);
        p.saveData();
        Msg.ok(p, "Just kidding! Your things are back.");
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent e) {
        giveBack(e.getPlayer()); // the server stopped while they were hidden
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        giveBack(e.getPlayer());
    }

    /** Dying in those seconds is like dying with the things on them. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        if (e.getKeepInventory()) {
            giveBack(p);
            return;
        }
        Map<Integer, ItemStack> items = noted(p);
        if (items == null) return;
        for (ItemStack item : items.values()) if (!item.containsEnchantment(Enchantment.VANISHING_CURSE)) e.getDrops().add(item);
        p.getPersistentDataContainer().remove(KEY);
    }

    // ---- nothing is moved, picked up or traded meanwhile

    private static void hold(Cancellable e, org.bukkit.entity.Entity who) {
        if (who instanceof Player p && has(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) {
        hold(e, e.getWhoClicked());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent e) {
        hold(e, e.getWhoClicked());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onOpen(InventoryOpenEvent e) {
        hold(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent e) {
        hold(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPickup(EntityPickupItemEvent e) {
        hold(e, e.getEntity());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUse(PlayerInteractEvent e) {
        hold(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUseEntity(PlayerInteractEntityEvent e) {
        hold(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        if (has(e.getPlayer())) {
            e.setCancelled(true);
            Msg.err(e.getPlayer(), "Not right now. Wait a few seconds.");
        }
    }
}
