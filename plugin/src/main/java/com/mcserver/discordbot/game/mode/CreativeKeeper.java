package com.mcserver.discordbot.game.mode;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Keeps survival items apart from the creative plot world. On the way in, the player's inventory and state are saved
 * and only then cleared; on the way out the creative items are removed and the saved ones come back.
 *
 * <p>Whether a player currently holds creative items is a mark stored in the same player file as the inventory, so
 * after a crash the two always agree: marked means the saved copy is the real inventory, unmarked means the saved
 * copy is out of date and is ignored. Nothing is ever added on top of what a player holds, only replaced, so a crash
 * cannot duplicate items. The listener is shared and always on, because someone marked must get their items back
 * even when the plots module was switched off meanwhile. Main thread only.
 */
public final class CreativeKeeper implements Listener {

    /** Modules whose commands could carry creative items out of the plot world. */
    private static final Set<String> CLOSED_MODULES = Set.of("trade", "auction", "shop", "backpacks", "kits", "crates", "banknotes", "hearts", "islands", "mines", "arenas", "chestshops");

    private final Plugin plugin;
    private final Database db;
    private final NamespacedKey key;
    private final Predicate<World> creative;
    private final Map<UUID, KeptState> kept = new HashMap<>();
    /** Players whose items are being saved or fetched: they may not touch items until it is done. */
    private final Set<UUID> pending = new HashSet<>();

    /** @param creative true for a world where players should be in creative right now */
    public CreativeKeeper(Plugin plugin, Database db, Predicate<World> creative) {
        this.plugin = plugin;
        this.db = db;
        this.key = new NamespacedKey(plugin, "creative_kept");
        this.creative = creative;
    }

    public boolean holds(Player player) {
        return player.getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    /** True while the player's items are kept aside, or are just being saved or fetched. */
    public boolean busy(Player player) {
        return holds(player) || pending.contains(player.getUniqueId());
    }

    /** Why a command is refused while the player's survival items are kept aside, or null. */
    public String refusal(Player player, String command, String moduleId) {
        if (!busy(player)) return null;
        return handsOut(command, moduleId) ? "That is closed in the creative plot world. Leave it first." : null;
    }

    /** Commands that give, take or move items or money, or bring a player somewhere: closed while own items are kept aside. */
    public static boolean handsOut(String command, String moduleId) {
        return command.equalsIgnoreCase("collect") || (moduleId != null && CLOSED_MODULES.contains(moduleId))
                || List.of("invsee", "enderchest", "repair").contains(command.toLowerCase(java.util.Locale.ROOT));
    }

    /** Brings one player in line with the world they are in. */
    public void check(Player player) {
        if (player.isDead() || pending.contains(player.getUniqueId())) return;
        boolean inside = creative.test(player.getWorld());
        if (inside && !holds(player)) enter(player, 0);
        else if (!inside && holds(player)) leave(player);
        else if (inside && !kept.containsKey(player.getUniqueId())) fetch(player, k -> kept.put(player.getUniqueId(), k));
    }

    /** Gives everyone online their items back where they stand (plots switched off, or the server stopping). */
    public void releaseAll() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!holds(p)) continue;
            KeptState k = kept.remove(p.getUniqueId());
            if (k != null) restore(p, k); // without a copy in memory the mark stays, and joining again restores it
        }
    }

    private void enter(Player player, int attempt) {
        UUID uuid = player.getUniqueId();
        KeptState now = KeptState.of(player);
        String data;
        try {
            data = now.encode();
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save the inventory of " + player.getName() + ": " + e.getMessage());
            Msg.err(player, "Your items could not be put aside, so you stay in survival here.");
            return;
        }
        pending.add(uuid);
        Tasks.db(plugin, db, () -> {
            db.update("INSERT INTO mc_kept_inventories(uuid, data, saved_at) VALUES (?,?,?)"
                    + " ON CONFLICT(uuid) DO UPDATE SET data = excluded.data, saved_at = excluded.saved_at", uuid.toString(), data, Instant.now().getEpochSecond());
            return true;
        }, ok -> {
            pending.remove(uuid);
            Player p = Bukkit.getPlayer(uuid);
            if (p != player || p.isDead() || !creative.test(p.getWorld())) return; // left again: nothing was taken
            if (ok == null) {
                Msg.err(p, "Your items could not be put aside, so you stay in survival here.");
                return;
            }
            if (!now.sameItems(p)) { // something changed meanwhile: save again
                if (attempt < 5) enter(p, attempt + 1);
                else Msg.err(p, "Your items kept changing, so you stay in survival here. Come back in to try again.");
                return;
            }
            p.closeInventory();
            p.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
            kept.put(uuid, now);
            KeptState.clear(p);
            p.setGameMode(GameMode.CREATIVE);
            p.saveData();
            Msg.info(p, "You are in creative here. Your survival items are kept and come back when you leave.");
        });
    }

    private void leave(Player player) {
        KeptState k = kept.remove(player.getUniqueId());
        if (k != null) {
            restore(player, k);
            return;
        }
        player.closeInventory();
        KeptState.clear(player);
        player.setGameMode(GameMode.SURVIVAL);
        fetch(player, loaded -> restore(player, loaded));
    }

    private void fetch(Player player, java.util.function.Consumer<KeptState> then) {
        UUID uuid = player.getUniqueId();
        pending.add(uuid);
        Tasks.db(plugin, db, () -> db.queryOne("SELECT data FROM mc_kept_inventories WHERE uuid = ?", r -> r.getString(1), uuid.toString()), data -> {
            pending.remove(uuid);
            Player p = Bukkit.getPlayer(uuid);
            if (p != player) return; // the mark is still on them: the next join tries again
            KeptState k = null;
            try {
                k = data == null ? null : KeptState.decode(data);
            } catch (IOException | ClassNotFoundException | RuntimeException e) {
                plugin.getLogger().warning("The kept inventory of " + p.getName() + " could not be read: " + e);
            }
            if (k == null) {
                Msg.err(p, "Your survival items could not be loaded. They are still stored; please tell staff and rejoin to try again.");
                return;
            }
            then.accept(k);
            check(p); // they may have changed worlds while it loaded
        });
    }

    private void restore(Player p, KeptState k) {
        k.restore(p);
        p.getPersistentDataContainer().remove(key);
        p.saveData(); // items and mark reach the disk together
    }

    // ---- events

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) {
        check(e.getPlayer());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        check(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        kept.remove(e.getPlayer().getUniqueId());
        pending.remove(e.getPlayer().getUniqueId());
    }

    /** Creative items never drop. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent e) {
        if (!holds(e.getEntity())) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
        e.setKeepInventory(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent e) {
        if (e.getPlayer() instanceof Player p && e.getInventory().getType() == InventoryType.ENDER_CHEST && holds(p)) {
            e.setCancelled(true);
            Msg.err(p, "Ender chests are closed in the creative plot world.");
        }
    }

    private void hold(Cancellable e, UUID uuid) {
        if (pending.contains(uuid)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) {
        hold(e, e.getWhoClicked().getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent e) {
        hold(e, e.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPickup(EntityPickupItemEvent e) {
        hold(e, e.getEntity().getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUse(PlayerInteractEvent e) {
        hold(e, e.getPlayer().getUniqueId());
    }
}
