package com.mcserver.discordbot.game.util;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/** Inventory helpers shared by trading and kits. */
public final class Inventories {

    private Inventories() { }

    /** Whether all these items would fit in the player's main inventory (merging with existing stacks counts). */
    public static boolean canFit(Player player, List<ItemStack> items) {
        Inventory scratch = Bukkit.createInventory(null, 36);
        ItemStack[] current = player.getInventory().getStorageContents();
        for (int i = 0; i < current.length && i < 36; i++) {
            if (current[i] != null) scratch.setItem(i, current[i].clone());
        }
        for (ItemStack item : items) {
            if (item == null) continue;
            if (!scratch.addItem(item.clone()).isEmpty()) return false;
        }
        return true;
    }

    /** Gives items; anything that does not fit is dropped at the player's feet so nothing is ever lost. */
    public static void giveOrDrop(Player player, List<ItemStack> items) {
        for (ItemStack item : items) {
            if (item == null) continue;
            Map<Integer, ItemStack> left = player.getInventory().addItem(item.clone());
            for (ItemStack rest : left.values()) player.getWorld().dropItemNaturally(player.getLocation(), rest);
        }
    }

    public static String encode(List<ItemStack> items) {
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
             BukkitObjectOutputStream out = new BukkitObjectOutputStream(bytes)) {
            out.writeInt(items.size());
            for (ItemStack item : items) out.writeObject(item);
            out.flush();
            return Base64.getEncoder().encodeToString(bytes.toByteArray());
        } catch (IOException e) {
            throw new IllegalStateException("Could not serialise items", e);
        }
    }

    public static List<ItemStack> decode(String data) {
        List<ItemStack> items = new ArrayList<>();
        try (BukkitObjectInputStream in = new BukkitObjectInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(data)))) {
            int count = in.readInt();
            for (int i = 0; i < count; i++) {
                Object o = in.readObject();
                if (o instanceof ItemStack stack) items.add(stack);
            }
        } catch (IOException | ClassNotFoundException | IllegalArgumentException e) {
            throw new IllegalStateException("Could not read stored items", e);
        }
        return items;
    }

    /** Like {@link #decode}, but every item stays in its slot: empty ones are null. */
    public static List<ItemStack> decodeSlots(String data) {
        List<ItemStack> items = new ArrayList<>();
        try (BukkitObjectInputStream in = new BukkitObjectInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(data)))) {
            int count = in.readInt();
            for (int i = 0; i < count; i++) items.add((ItemStack) in.readObject());
        } catch (IOException | ClassNotFoundException | IllegalArgumentException | ClassCastException e) {
            throw new IllegalStateException("Could not read stored items", e);
        }
        return items;
    }

    /** "64x DIAMOND, 1x NETHERITE_SWORD" - for logs. */
    public static String summarise(List<ItemStack> items) {
        if (items.isEmpty()) return "(nothing)";
        StringBuilder sb = new StringBuilder();
        for (ItemStack item : items) {
            if (item == null) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(item.getAmount()).append("x ").append(item.getType().name());
        }
        return sb.toString();
    }
}
