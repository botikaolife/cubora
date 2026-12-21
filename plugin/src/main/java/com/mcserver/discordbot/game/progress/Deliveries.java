package com.mcserver.discordbot.game.progress;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.util.Inventories;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hands delivery-box items to players: {@code /collect}, and automatically after a purchase or a crate opening.
 * Shared, not a module (like the audit trail): items owed to a player must stay collectable whatever is switched off.
 */
public final class Deliveries implements CommandExecutor, Listener {

    private final Plugin plugin;
    private final Database db;
    private final DeliveryStore store;
    private final Set<UUID> busy = ConcurrentHashMap.newKeySet();

    public Deliveries(Plugin plugin, Database db, DeliveryStore store) {
        this.plugin = plugin;
        this.db = db;
        this.store = store;
    }

    public DeliveryStore store() {
        return store;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players have a delivery box.");
            return true;
        }
        collect(player, true);
        return true;
    }

    /** Gives the player what is waiting for them; items that do not fit are dropped at their feet. Main thread. */
    public void collect(Player player, boolean sayIfEmpty) {
        UUID id = player.getUniqueId();
        if (!busy.add(id)) return;
        Tasks.db(plugin, db, () -> store.take(id, 36), rows -> {
            busy.remove(id);
            if (rows == null) {
                Msg.err(player, "Could not open your delivery box (database error).");
                return;
            }
            if (rows.isEmpty()) {
                if (sayIfEmpty) Msg.info(player, "Your delivery box is empty.");
                return;
            }
            if (!player.isOnline()) {
                db.async(() -> store.restore(id, rows, Instant.now().getEpochSecond()));
                return;
            }
            List<ItemStack> items = new ArrayList<>();
            List<DeliveryStore.Row> unreadable = new ArrayList<>();
            for (DeliveryStore.Row row : rows) {
                try {
                    items.addAll(decode(row.item()));
                } catch (RuntimeException e) {
                    unreadable.add(row); // kept for staff to look at rather than lost
                    plugin.getLogger().warning("Delivery " + row.id() + " could not be read: " + e.getMessage());
                }
            }
            if (!unreadable.isEmpty()) db.async(() -> store.restore(id, unreadable, Instant.now().getEpochSecond()));
            Inventories.giveOrDrop(player, items);
            Msg.ok(player, "Collected " + rows.size() + (rows.size() == 1 ? " delivery." : " deliveries.")
                    + (rows.size() == 36 ? " There is more: /collect again." : ""));
        });
    }

    /** Main thread (item decoding uses Bukkit). */
    static List<ItemStack> decode(String data) {
        if (data.startsWith("plain:")) {
            String[] parts = data.split(":");
            Material material = parts.length == 3 ? Material.matchMaterial(parts[1]) : null;
            if (material == null) return List.of();
            long left = Long.parseLong(parts[2]);
            List<ItemStack> out = new ArrayList<>();
            while (left > 0) {
                int n = (int) Math.min(left, material.getMaxStackSize());
                out.add(new ItemStack(material, n));
                left -= n;
            }
            return out;
        }
        return Inventories.decode(data);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        Tasks.db(plugin, db, () -> store.count(id), n -> {
            if (n != null && n > 0 && player.isOnline()) Msg.info(player, "You have " + n + " item deliveries waiting: /collect");
        });
    }
}
