package com.mcserver.discordbot.game.arena;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.SavedLocation;
import com.mcserver.discordbot.game.hub.HubPerks;
import com.mcserver.discordbot.game.mode.KeptState;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Places;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Keeps a player's items, health, place and game mode while they are in an arena. Works like {@code CreativeKeeper}:
 * the copy is stored first, then the player is marked and emptied in one save of their player file. Marked means the
 * stored copy is real, unmarked means it is old, so a crash at any moment neither loses nor doubles items.
 *
 * <p>The listener is shared and always on: someone marked gets their things back on joining even when the arenas
 * module was switched off meanwhile. Main thread only.
 */
public final class PlayerKeeper implements Listener {

    private record Held(KeptState state, SavedLocation place, boolean flight) { }

    private final Plugin plugin;
    private final Database db;
    /** The player's own items are kept aside. */
    private final NamespacedKey heldKey;
    /** The player has their items back but still has to be brought back to this place. */
    private final NamespacedKey returnKey;
    private final Map<UUID, Held> held = new HashMap<>();
    /** Players whose things are being saved or fetched: they may not touch items until it is done. */
    private final Set<UUID> pending = new HashSet<>();
    private boolean moving;

    public PlayerKeeper(Plugin plugin, Database db) {
        this.plugin = plugin;
        this.db = db;
        this.heldKey = new NamespacedKey(plugin, "arena_kept");
        this.returnKey = new NamespacedKey(plugin, "arena_return");
    }

    public boolean holds(Player p) {
        return p.getPersistentDataContainer().has(heldKey, PersistentDataType.BYTE);
    }

    /** True while the player's items are kept aside, or are just being saved or fetched. */
    public boolean busy(Player p) {
        return holds(p) || pending.contains(p.getUniqueId());
    }

    /** True while this class or a match moves somebody, so that teleport is not refused. */
    boolean moving() {
        return moving;
    }

    /** Teleports for a match: other rules about teleports do not apply. */
    boolean move(Player p, Location to) {
        boolean before = moving;
        moving = true;
        try {
            p.leaveVehicle();
            p.eject();
            p.setFallDistance(0);
            return p.teleport(to);
        } finally {
            moving = before;
        }
    }

    // ---- in

    /** Saves and empties the player, then calls {@code then} with true; with false nothing was taken. */
    void enter(Player player, Consumer<Boolean> then) {
        player.closeInventory(); // a trade or menu hands its items back first
        enter(player, 0, then);
    }

    private void enter(Player player, int attempt, Consumer<Boolean> then) {
        UUID uuid = player.getUniqueId();
        if (busy(player) || player.isDead()) {
            then.accept(false);
            return;
        }
        Held now = new Held(KeptState.of(player), SavedLocation.of(player.getLocation()), player.getAllowFlight() && !HubPerks.lent(player));
        String data;
        try {
            data = now.state().encode();
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save the inventory of " + player.getName() + ": " + e.getMessage());
            then.accept(false);
            return;
        }
        pending.add(uuid);
        Tasks.db(plugin, db, () -> {
            db.update("INSERT INTO mc_match_kept(uuid, data, place, saved_at) VALUES (?,?,?,?) ON CONFLICT(uuid) DO UPDATE"
                    + " SET data = excluded.data, place = excluded.place, saved_at = excluded.saved_at",
                    uuid.toString(), data, Places.write(now.place()), Instant.now().getEpochSecond());
            return true;
        }, ok -> {
            Player p = Bukkit.getPlayer(uuid);
            if (p != player) { // left meanwhile; quitting already cleared the pending mark, and a new login has its own
                then.accept(false);
                return;
            }
            pending.remove(uuid);
            if (ok == null || p.isDead()) {
                then.accept(false);
                return;
            }
            p.closeInventory();
            if (!now.state().sameItems(p)) { // something changed meanwhile: save again
                if (attempt < 5) enter(p, attempt + 1, then);
                else then.accept(false);
                return;
            }
            p.getPersistentDataContainer().set(heldKey, PersistentDataType.BYTE, (byte) 1);
            held.put(uuid, now);
            KeptState.clear(p);
            p.saveData();
            then.accept(true);
        });
    }

    // ---- out

    /** Gives the player their things back and brings them to where they were. Safe to call for anyone. */
    void leave(Player p) {
        if (!holds(p)) return;
        Held h = held.remove(p.getUniqueId());
        if (h == null) fetch(p);
        else giveBack(p, h, true);
    }

    private void giveBack(Player p, Held h, boolean bring) {
        h.state().restore(p);
        p.setAllowFlight(h.flight() || p.getAllowFlight());
        p.setFireTicks(0);
        p.setFreezeTicks(0);
        p.setFallDistance(0);
        p.getPersistentDataContainer().remove(heldKey);
        p.getPersistentDataContainer().set(returnKey, PersistentDataType.STRING, Places.write(h.place()));
        p.saveData(); // items and mark reach the disk together
        if (bring) bringBack(p);
    }

    private void bringBack(Player p) {
        SavedLocation place = Places.read(p.getPersistentDataContainer().get(returnKey, PersistentDataType.STRING));
        Location to = place == null ? null : place.toLocation();
        if (to == null) to = Bukkit.getWorlds().get(0).getSpawnLocation().add(0.5, 0, 0.5);
        if (move(p, to)) p.getPersistentDataContainer().remove(returnKey);
        else Msg.err(p, "Something stopped the way back. Join again to try once more.");
    }

    private void fetch(Player player) {
        UUID uuid = player.getUniqueId();
        if (!pending.add(uuid)) return;
        Tasks.db(plugin, db, () -> db.queryOne("SELECT data, place FROM mc_match_kept WHERE uuid = ?",
                r -> new String[] {r.getString(1), r.getString(2)}, uuid.toString()), row -> {
            if (Bukkit.getPlayer(uuid) != player) return; // the mark is still on them: the next join tries again
            pending.remove(uuid);
            try {
                if (row != null) {
                    giveBack(player, new Held(KeptState.decode(row[0]), Places.read(row[1]), false), true);
                    Msg.info(player, "You got your items back from the arena.");
                    return;
                }
            } catch (IOException | ClassNotFoundException | RuntimeException e) {
                plugin.getLogger().warning("The kept inventory of " + player.getName() + " could not be read: " + e);
            }
            Msg.err(player, "Your items could not be loaded. They are still stored; please tell staff and rejoin to try again.");
        });
    }

    /** Everyone online gets their things back where they are (module off, or the server stopping). */
    void releaseAll() {
        for (Player p : Bukkit.getOnlinePlayers()) if (held.containsKey(p.getUniqueId())) leave(p);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (holds(p)) fetch(p);
        else if (p.getPersistentDataContainer().has(returnKey, PersistentDataType.STRING)) bringBack(p);
    }

    /**
     * The items go back at once, so the player file that is saved next is right. The way back waits for the next join:
     * a player who is leaving should not change worlds.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        pending.remove(p.getUniqueId());
        Held h = held.remove(p.getUniqueId());
        if (h != null && holds(p)) giveBack(p, h, false);
    }

    /** Runs last, so a rule that refuses teleports (a fight, a world list) cannot trap someone in an arena. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onTeleport(PlayerTeleportEvent e) {
        if (moving) e.setCancelled(false);
        else if (busy(e.getPlayer())) e.setCancelled(true);
    }

    // ---- nobody touches items while they are being saved or fetched

    private void hold(Cancellable e, UUID uuid) {
        if (pending.contains(uuid)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) {
        hold(e, e.getWhoClicked().getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onOpen(InventoryOpenEvent e) {
        hold(e, e.getPlayer().getUniqueId());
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
