package com.mcserver.discordbot.game.backpack;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.util.Inventories;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The {@code backpacks} module: {@code /backpack} opens a personal 27-slot store (54 with
 * {@code minecord.backpack.large}) that is saved when it closes. One backpack can be open at a time per player, and the
 * next open waits until the last save is written, so items cannot be duplicated by reopening quickly.
 */
public final class BackpackModule implements CommandExecutor, Listener {

    private final Plugin plugin;
    private final Database db;
    private final BackpackStore store;
    /** Players whose backpack is open or still being saved. */
    private final Map<UUID, Holder> open = new ConcurrentHashMap<>();

    public BackpackModule(Plugin plugin, Database db, BackpackStore store) {
        this.plugin = plugin;
        this.db = db;
        this.store = store;
    }

    private static final class Holder implements InventoryHolder {
        private final UUID owner;
        private Inventory inventory;
        private boolean saved;

        Holder(UUID owner) {
            this.owner = owner;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players have a backpack.");
            return true;
        }
        UUID id = player.getUniqueId();
        Holder holder = new Holder(id);
        if (open.putIfAbsent(id, holder) != null) {
            Msg.err(sender, "Your backpack is still being saved. Try again in a moment.");
            return true;
        }
        Tasks.db(plugin, db, () -> {
            String data = store.load(id);
            return data == null ? "" : data;
        }, data -> {
            if (data == null || !player.isOnline()) {
                open.remove(id);
                if (data == null) Msg.err(sender, "Could not open your backpack (database error).");
                return;
            }
            List<ItemStack> items;
            try {
                items = data.isEmpty() ? List.of() : Inventories.decode(data);
            } catch (RuntimeException e) {
                open.remove(id);
                Msg.err(sender, "Your backpack could not be read. Staff can see why in the server log.");
                plugin.getLogger().warning("Backpack of " + player.getName() + " could not be read: " + e.getMessage());
                return;
            }
            int used = 0;
            for (int i = 0; i < items.size(); i++) if (items.get(i) != null) used = i + 1;
            int size = player.hasPermission("minecord.backpack.large") || used > 27 ? 54 : 27;
            holder.inventory = Bukkit.createInventory(holder, size, net.kyori.adventure.text.Component.text("Backpack"));
            for (int i = 0; i < items.size() && i < size; i++) holder.inventory.setItem(i, items.get(i));
            player.openInventory(holder.inventory);
        });
        return true;
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof Holder holder && open.get(holder.owner) == holder) save(holder);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Holder holder = open.get(event.getPlayer().getUniqueId());
        if (holder != null && holder.inventory != null) save(holder);
    }

    private void save(Holder holder) {
        if (holder.saved || holder.inventory == null) return; // close, quit and module stop can all arrive: save once
        holder.saved = true;
        List<ItemStack> contents = new ArrayList<>(Arrays.asList(holder.inventory.getContents()));
        String data = Inventories.encode(contents.stream().map(i -> i == null ? null : i.clone()).toList());
        long now = Instant.now().getEpochSecond();
        holder.inventory.clear(); // the saved copy is now the only one
        db.async(() -> {
            try {
                store.save(holder.owner, data, now);
            } finally {
                open.remove(holder.owner, holder);
            }
        });
    }

    /** Module stop: save and close every open backpack (the close listener is already gone). */
    public void stop() {
        for (Holder holder : new ArrayList<>(open.values())) {
            if (holder.inventory == null) continue;
            List<org.bukkit.entity.HumanEntity> viewers = new ArrayList<>(holder.inventory.getViewers());
            save(holder);
            for (org.bukkit.entity.HumanEntity viewer : viewers) viewer.closeInventory();
        }
    }
}
