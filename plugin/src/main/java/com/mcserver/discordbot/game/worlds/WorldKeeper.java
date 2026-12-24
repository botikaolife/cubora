package com.mcserver.discordbot.game.worlds;

import com.mcserver.discordbot.compat.ServerCompat;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.SavedLocation;
import com.mcserver.discordbot.game.mode.KeptState;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Gives every game world its own items, ender chest, XP, health and bed. A mark in the player file says to which world
 * the items belong that the player carries. On a change the old things are stored first, and only then replaced
 * together with the mark in one save of the player file. So the stored copy of the marked world is always out of date
 * and never used, and a crash at any moment neither loses nor doubles items: the change is simply made again.
 *
 * <p>The listener is always on, because someone marked must get their own items back even when the worlds module was
 * switched off meanwhile. Main thread only.
 */
public final class WorldKeeper implements Listener {

    private static final int FULL_FOOD = 20;

    private final Plugin plugin;
    private final Database db;
    private final WorldStore store;
    private final NamespacedKey key;
    /** Players whose things are being stored and fetched: they may not touch items until it is done. */
    private final Set<UUID> pending = new HashSet<>();
    /** Players whose things in some world could not be read; not tried again until they come back. */
    private final Map<UUID, String> failed = new HashMap<>();
    /** Where players last stood in a world they left. */
    private final Map<UUID, SavedLocation> left = new HashMap<>();
    private Function<Player, String> wanted = p -> WorldBook.MAIN;
    private Function<String, String> worldId = w -> WorldBook.MAIN;
    private Function<Player, GameMode> mode = p -> Bukkit.getDefaultGameMode();
    private Predicate<Player> busy = p -> false;
    private Consumer<Player> arrived = p -> { };
    private java.util.function.BiConsumer<Player, String> first = (p, world) -> { };

    public WorldKeeper(Plugin plugin, Database db, WorldStore store) {
        this.plugin = plugin;
        this.db = db;
        this.store = store;
        this.key = new NamespacedKey(plugin, "world_items");
    }

    /**
     * @param wanted  whose items the player should carry now
     * @param worldId the game world of a server world
     * @param mode    how a player starts in the world they are in
     */
    void rules(Function<Player, String> wanted, Function<String, String> worldId, Function<Player, GameMode> mode) {
        this.wanted = wanted;
        this.worldId = worldId;
        this.mode = mode;
    }

    /** @param busy someone else keeps this player's items right now @param arrived called when a player has the right items */
    public void others(Predicate<Player> busy, Consumer<Player> arrived) {
        this.busy = busy;
        this.arrived = arrived;
    }

    /** @param first called when a player begins in a world with nothing, with the name their items there go by */
    public void onFirst(java.util.function.BiConsumer<Player, String> first) {
        this.first = first;
    }

    String carries(Player p) {
        return p.getPersistentDataContainer().getOrDefault(key, PersistentDataType.STRING, WorldBook.MAIN);
    }

    /** True when the player carries what belongs to the world they are in, and nobody else keeps items of theirs. */
    boolean settled(Player p) {
        return !pending(p) && !busy.test(p) && carries(p).equals(wanted.apply(p));
    }

    /** True while the player's things are on their way. */
    public boolean pending(Player p) {
        return pending.contains(p.getUniqueId());
    }

    /** Brings the player's things in line with the world they are in. Safe to call at any time. */
    void check(Player p) {
        UUID uuid = p.getUniqueId();
        if (!p.isOnline() || p.isDead() || pending.contains(uuid) || busy.test(p)) return;
        String from = carries(p);
        String to = wanted.apply(p);
        if (from.equals(to) || to.equals(failed.get(uuid))) return;
        p.closeInventory(); // a trade or menu hands its items back first
        KeptState now = KeptState.of(p);
        ItemStack[] ender = copy(p.getEnderChest().getContents());
        SavedLocation place = left.get(uuid);
        if (place != null && !worldId.apply(place.world()).equals(from)) place = null;
        WorldStore.Kept data;
        try {
            data = new WorldStore.Kept(now.encode(), items(ender).encode(), place, ServerCompat.bed(p));
        } catch (IOException e) {
            plugin.getLogger().warning("Could not store the things of " + p.getName() + ": " + e.getMessage());
            failed.put(uuid, to);
            Msg.err(p, "Your items could not be put away, so you keep them here.");
            return;
        }
        pending.add(uuid);
        Tasks.db(plugin, db, () -> {
            WorldStore.Kept there = store.swap(uuid, from, data, to, Instant.now().getEpochSecond());
            return new WorldStore.Kept[] {there};
        }, answer -> {
            if (Bukkit.getPlayer(uuid) != p) return; // left meanwhile: nothing was taken, and quitting cleared the pending mark
            pending.remove(uuid);
            // On a failure or a change meanwhile nothing was taken either; the next check tries again.
            if (answer == null || p.isDead() || busy.test(p) || !to.equals(wanted.apply(p))) return;
            if (!now.sameItems(p) || !Arrays.equals(ender, p.getEnderChest().getContents())) {
                check(p);
                return;
            }
            give(p, to, answer[0]);
        });
    }

    private void give(Player p, String to, WorldStore.Kept there) {
        KeptState state = null;
        KeptState ender = null;
        if (there != null) {
            try {
                state = KeptState.decode(there.data());
                ender = KeptState.decode(there.ender());
            } catch (IOException | ClassNotFoundException | RuntimeException e) {
                plugin.getLogger().warning("The things of " + p.getName() + " in the world " + to + " could not be read: " + e);
                failed.put(p.getUniqueId(), to);
                Msg.err(p, "Your items of this world could not be loaded. They are still stored; please tell staff and rejoin to try again.");
                return;
            }
        }
        p.closeInventory();
        if (state != null) {
            state.restore(p);
            p.getEnderChest().setContents(ender.items());
        } else {
            KeptState.clear(p);
            p.getEnderChest().clear();
            p.setFoodLevel(FULL_FOOD);
            p.setSaturation(5);
            p.setExhaustion(0);
            p.setGameMode(mode.apply(p));
            AttributeInstance health = p.getAttribute(ServerCompat.maxHealth());
            p.setHealth(health == null ? 20 : health.getValue());
        }
        p.setFireTicks(0);
        p.setFallDistance(0);
        ServerCompat.bed(p, there == null ? null : there.bed());
        if (to.equals(WorldBook.MAIN)) p.getPersistentDataContainer().remove(key);
        else p.getPersistentDataContainer().set(key, PersistentDataType.STRING, to);
        p.saveData(); // things and mark reach the disk together
        failed.remove(p.getUniqueId());
        arrived.accept(p);
        if (there == null) first.accept(p, to);
    }

    /** A list of items in the form that {@link KeptState} already knows how to write. */
    private static KeptState items(ItemStack[] list) {
        return new KeptState(list, 0, 0, 0, 0, 0, GameMode.SURVIVAL, List.of());
    }

    private static ItemStack[] copy(ItemStack[] list) {
        ItemStack[] out = new ItemStack[list.length];
        for (int i = 0; i < list.length; i++) out[i] = list[i] == null ? null : list[i].clone();
        return out;
    }

    // ---- when to look

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        Location to = e.getTo();
        if (to == null || busy.test(e.getPlayer()) || worldId.apply(e.getFrom().getWorld().getName()).equals(worldId.apply(to.getWorld().getName()))) return;
        left.put(e.getPlayer().getUniqueId(), SavedLocation.of(e.getFrom()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) {
        check(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        check(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        UUID uuid = e.getPlayer().getUniqueId();
        pending.remove(uuid);
        failed.remove(uuid);
        left.remove(uuid);
    }

    // ---- nobody touches or loses items while they are on their way

    private void hold(Cancellable e, UUID uuid) {
        if (pending.contains(uuid)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) {
        hold(e, e.getWhoClicked().getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent e) {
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

    @EventHandler(priority = EventPriority.LOWEST)
    public void onEntity(PlayerInteractEntityEvent e) {
        hold(e, e.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        hold(e, e.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent e) {
        hold(e, e.getEntity().getUniqueId());
    }
}
