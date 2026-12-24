package com.mcserver.discordbot.game.backpack;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.util.Inventories;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The {@code backpacks} module, shown as "Double ender chest" (the id stayed, so settings and stored items carry on).
 * {@code /enderchest} opens 54 slots: the upper half is Minecraft's own ender chest, the lower half is stored by
 * Cubora, where backpacks used to be. What a bigger backpack held beyond that is on {@code /enderchest 2}.
 *
 * <p>The upper half is copied back into the real ender chest after every click, so the two never differ for longer
 * than a tick. One view can be open at a time per player, and the next one waits until the last save is written.
 */
public final class BackpackModule implements CommandExecutor, Listener {

    private static final int HALF = 27;
    private static final int STORED = 2 * HALF;

    private final Plugin plugin;
    private final Database db;
    private final BackpackStore store;
    private final SettingsService settings;
    /** Players whose chest is open or still being saved. */
    private final Map<UUID, Holder> open = new ConcurrentHashMap<>();

    public BackpackModule(Plugin plugin, Database db, BackpackStore store, SettingsService settings) {
        this.plugin = plugin;
        this.db = db;
        this.store = store;
        this.settings = settings;
    }

    private static final class Holder implements InventoryHolder {
        private final UUID owner;
        private final boolean second;
        private Inventory inventory;
        private Player player;
        /** Where the upper half belongs: another world can mean another ender chest. */
        private World world;
        /** All stored slots, also those this view does not show. */
        private ItemStack[] stored;
        private boolean saved;

        Holder(UUID owner, boolean second) {
            this.owner = owner;
            this.second = second;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players have an ender chest.");
            return true;
        }
        open(player, args.length > 0 && args[0].equals("2"));
        return true;
    }

    private void open(Player player, boolean second) {
        UUID id = player.getUniqueId();
        Holder holder = new Holder(id, second);
        if (open.putIfAbsent(id, holder) != null) {
            Msg.err(player, "Your ender chest is still being saved. Try again in a moment.");
            return;
        }
        Tasks.db(plugin, db, () -> {
            String data = store.load(id);
            return data == null ? "" : data;
        }, data -> {
            if (data == null || !player.isOnline()) {
                open.remove(id);
                if (data == null) Msg.err(player, "Could not open your ender chest (database error).");
                return;
            }
            List<ItemStack> items;
            try {
                items = data.isEmpty() ? List.of() : Inventories.decodeSlots(data);
            } catch (RuntimeException e) {
                open.remove(id);
                Msg.err(player, "Your ender chest could not be read. Staff can see why in the server log.");
                plugin.getLogger().warning("Ender chest of " + player.getName() + " could not be read: " + e.getMessage());
                return;
            }
            holder.stored = new ItemStack[Math.max(STORED, items.size())];
            for (int i = 0; i < items.size(); i++) holder.stored[i] = items.get(i);
            boolean more = false;
            for (int i = HALF; i < holder.stored.length; i++) more |= holder.stored[i] != null;
            if (second && !more && !player.hasPermission("cubora.backpack.large")) {
                open.remove(id);
                Msg.err(player, "You have no second ender chest page.");
                return;
            }
            holder.player = player;
            holder.world = player.getWorld();
            holder.inventory = Bukkit.createInventory(holder, second ? HALF : STORED,
                    Component.text(second ? "Ender chest, page 2" : "Ender chest"));
            if (second) {
                for (int i = 0; i < HALF; i++) holder.inventory.setItem(i, holder.stored[HALF + i]);
            } else {
                ItemStack[] ender = player.getEnderChest().getContents();
                for (int i = 0; i < HALF; i++) {
                    holder.inventory.setItem(i, ender[i]);
                    holder.inventory.setItem(HALF + i, holder.stored[i]);
                }
            }
            if (player.openInventory(holder.inventory) == null) {
                holder.saved = true; // somebody else kept it closed: nothing was changed
                open.remove(id);
            }
        });
    }

    /** A click on an ender chest block opens the double one, through the command so that its rules hold. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND
                || event.getClickedBlock() == null || event.getClickedBlock().getType() != Material.ENDER_CHEST
                || event.useInteractedBlock() == Event.Result.DENY || player.getGameMode() == GameMode.SPECTATOR
                || player.isSneaking() && !player.getInventory().getItemInMainHand().getType().isAir()
                || !player.hasPermission("cubora.backpack") || !settings.getBoolean("backpacks.ender-chest-block")) return;
        event.setCancelled(true);
        player.performCommand("enderchest");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (event.getInventory().getHolder() instanceof Holder holder) Tasks.sync(plugin, () -> keep(holder));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof Holder holder) Tasks.sync(plugin, () -> keep(holder));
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

    /** Writes the upper half into the real ender chest. */
    private void keep(Holder holder) {
        if (holder.saved || holder.second || holder.inventory == null || holder.player.getWorld() != holder.world) return;
        ItemStack[] upper = new ItemStack[HALF];
        for (int i = 0; i < HALF; i++) {
            ItemStack item = holder.inventory.getItem(i);
            upper[i] = item == null ? null : item.clone();
        }
        holder.player.getEnderChest().setContents(upper);
    }

    private void save(Holder holder) {
        if (holder.saved || holder.inventory == null) return; // close, quit and module stop can all arrive: save once
        keep(holder);
        holder.saved = true;
        int from = holder.second ? HALF : 0;
        int shown = holder.second ? 0 : HALF;
        for (int i = 0; i < HALF; i++) {
            ItemStack item = holder.inventory.getItem(shown + i);
            holder.stored[from + i] = item == null ? null : item.clone();
        }
        List<ItemStack> contents = new ArrayList<>(java.util.Arrays.asList(holder.stored));
        String data = Inventories.encode(contents);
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

    /** Module stop: save and close every open chest (the close listener is already gone). */
    public void stop() {
        for (Holder holder : new ArrayList<>(open.values())) {
            if (holder.inventory == null) continue;
            List<org.bukkit.entity.HumanEntity> viewers = new ArrayList<>(holder.inventory.getViewers());
            save(holder);
            for (org.bukkit.entity.HumanEntity viewer : viewers) viewer.closeInventory();
        }
    }
}
