package com.mcserver.discordbot.game.stats;

import com.mcserver.discordbot.db.Database;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Mob;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Counts what players do. Counters live in memory (main thread only) and are written to the database
 * every minute, on quit and on shutdown as increments, so a crash loses at most a minute.
 */
public final class StatsTracker implements Listener {

    private static final long FLUSH_TICKS = 20L * 60;

    private final Plugin plugin;
    private final Database db;
    private final StatsStore store;
    private final Map<UUID, StatsStore.Delta> pending = new HashMap<>();
    private final Map<UUID, Long> lastMark = new HashMap<>();
    private BukkitTask flushTask;

    public StatsTracker(Plugin plugin, Database db, StatsStore store) {
        this.plugin = plugin;
        this.db = db;
        this.store = store;
    }

    public void start() {
        long now = Instant.now().getEpochSecond();
        for (Player p : Bukkit.getOnlinePlayers()) {
            lastMark.put(p.getUniqueId(), now);
        }
        flushTask = Bukkit.getScheduler().runTaskTimer(plugin, this::flushAll, FLUSH_TICKS, FLUSH_TICKS);
    }

    private StatsStore.Delta delta(UUID uuid) {
        return pending.computeIfAbsent(uuid, k -> new StatsStore.Delta());
    }

    /** Queues the player's pending increments for writing (playtime since the last flush included). */
    public void flush(UUID uuid) {
        long now = Instant.now().getEpochSecond();
        StatsStore.Delta d = pending.remove(uuid);
        Long mark = lastMark.get(uuid);
        if (d == null) d = new StatsStore.Delta();
        if (mark != null) {
            d.playSeconds += Math.max(0, now - mark);
            lastMark.put(uuid, now);
        }
        if (d.isEmpty()) return;
        StatsStore.Delta toWrite = d;
        db.async(() -> store.add(uuid, toWrite, now));
    }

    private void flushAll() {
        for (UUID uuid : new java.util.ArrayList<>(lastMark.keySet())) flush(uuid);
    }

    /** Plugin disabling: write synchronously because the database closes right after. */
    public void shutdown() {
        if (flushTask != null) flushTask.cancel();
        long now = Instant.now().getEpochSecond();
        for (UUID uuid : new java.util.ArrayList<>(lastMark.keySet())) {
            StatsStore.Delta d = pending.remove(uuid);
            if (d == null) d = new StatsStore.Delta();
            d.playSeconds += Math.max(0, now - lastMark.get(uuid));
            if (!d.isEmpty()) {
                try {
                    store.add(uuid, d, now);
                } catch (RuntimeException e) {
                    plugin.getLogger().warning("Could not save stats for " + uuid + ": " + e.getMessage());
                }
            }
        }
        lastMark.clear();
        pending.clear();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        long now = Instant.now().getEpochSecond();
        lastMark.put(uuid, now);
        db.async(() -> store.recordJoin(uuid, now));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        flush(uuid);
        lastMark.remove(uuid);
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        delta(victim.getUniqueId()).deaths++;
        Player killer = victim.getKiller();
        if (killer != null && !killer.getUniqueId().equals(victim.getUniqueId())) delta(killer.getUniqueId()).kills++;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMobDeath(EntityDeathEvent event) {
        Entity dead = event.getEntity();
        if (dead instanceof Player || !(dead instanceof Mob || dead instanceof Monster)) return;
        Player killer = event.getEntity().getKiller();
        if (killer != null) delta(killer.getUniqueId()).mobKills++;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        delta(event.getPlayer().getUniqueId()).broken++;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        delta(event.getPlayer().getUniqueId()).placed++;
    }
}
