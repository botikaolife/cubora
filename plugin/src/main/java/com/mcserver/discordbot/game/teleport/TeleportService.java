package com.mcserver.discordbot.game.teleport;

import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.rank.RankManager;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The one place every teleport goes through: safe-destination check, per-kind cooldown, warm-up with
 * cancel-on-move / cancel-on-damage, and remembering where the player came from for {@code /back}.
 * Main-thread only.
 */
public final class TeleportService implements Listener {

    public static final String PERM_BYPASS_WARMUP = "minecord.teleport.bypass-warmup";
    public static final String PERM_BYPASS_COOLDOWN = "minecord.teleport.bypass-cooldown";
    public static final String PERM_UNSAFE = "minecord.teleport.unsafe";
    public static final String PERM_BACK_DEATH = "minecord.back.death";

    private record Pending(Location origin, BukkitTask task) { }

    private final Plugin plugin;
    private final GameConfig config;
    private final RankManager ranks;
    private final Map<UUID, Pending> pending = new HashMap<>();
    private final Map<UUID, Location> lastLocation = new HashMap<>();
    private final TeleportCooldowns cooldowns = new TeleportCooldowns();

    public TeleportService(Plugin plugin, GameConfig config, RankManager ranks) {
        this.plugin = plugin;
        this.config = config;
        this.ranks = ranks;
    }

    // ---- cooldowns

    /** Seconds left before this player may use this kind of teleport again (0 = ready). */
    public long cooldownRemaining(Player player, String kind) {
        if (player.hasPermission(PERM_BYPASS_COOLDOWN)) return 0;
        return cooldowns.remainingSeconds(player.getUniqueId(), kind);
    }

    /** True when the player may go; otherwise tells them how long to wait and returns false. */
    public boolean checkCooldown(Player player, String kind) {
        long left = cooldownRemaining(player, kind);
        if (left <= 0) return true;
        Msg.err(player, "You can use that again in " + Durations.format(left) + ".");
        return false;
    }

    private void startCooldown(Player player, String kind) {
        cooldowns.start(player.getUniqueId(), kind, ranks.cooldown(player, kind, config.cooldownSeconds(kind)));
    }

    // ---- teleporting

    /**
     * Teleports after the configured warm-up. {@code kind} selects the cooldown and bypass rules;
     * {@code checkSafety} should be false for "go to a player" teleports. {@code onArrive} runs after a successful arrival.
     */
    public void teleport(Player player, Location destination, String kind, String label, boolean checkSafety, Runnable onArrive) {
        if (!worldLoaded(destination)) {
            Msg.err(player, "That destination's world is not loaded.");
            return;
        }
        if (player.isDead()) {
            Msg.err(player, "You can't teleport while you are dead.");
            return;
        }
        if (blockedWorld(destination.getWorld().getName()) && !player.hasPermission(PERM_BYPASS_WORLDS)) {
            Msg.err(player, "Teleporting into " + destination.getWorld().getName() + " is not allowed on this server.");
            return;
        }
        if (!checkCooldown(player, kind)) return;

        Location target = destination;
        if (checkSafety && config.safeCheck() && !player.hasPermission(PERM_UNSAFE)) {
            target = SafeLocation.adjust(destination);
            if (target == null) {
                Msg.err(player, label + " is blocked or unsafe right now (no floor, lava, or something in the way).");
                return;
            }
        }
        Location finalTarget = target;

        cancel(player, null);
        int warmup = player.hasPermission(PERM_BYPASS_WARMUP) ? 0 : ranks.warmup(player, config.warmupSeconds());
        if (warmup <= 0) {
            execute(player, finalTarget, kind, onArrive);
            return;
        }
        Msg.info(player, "Teleporting to " + label + " in " + warmup + "s"
                + (config.cancelOnMove() ? " - don't move" : "") + ".");
        UUID uuid = player.getUniqueId();
        BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Pending done = pending.remove(uuid);
            Player online = Bukkit.getPlayer(uuid);
            if (done == null || online == null) return;
            // Things can change during the warm-up: a cooldown of the same kind may have started, or the world may be gone.
            if (cooldownRemaining(online, kind) > 0) {
                Msg.err(online, "Teleport cancelled: you used that again while waiting.");
                return;
            }
            if (!worldLoaded(finalTarget)) {
                Msg.err(online, "Teleport cancelled: the destination's world is no longer loaded.");
                return;
            }
            execute(online, finalTarget, kind, onArrive);
        }, warmup * 20L);
        pending.put(uuid, new Pending(player.getLocation().clone(), task));
    }

    private static boolean worldLoaded(Location location) {
        return location != null && location.getWorld() != null && Bukkit.getWorld(location.getWorld().getUID()) != null;
    }

    private void execute(Player player, Location target, String kind, Runnable onArrive) {
        Location from = player.getLocation().clone();
        UUID uuid = player.getUniqueId();
        player.teleportAsync(target, PlayerTeleportEvent.TeleportCause.PLUGIN).thenAccept(success ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    Player online = Bukkit.getPlayer(uuid);
                    if (online == null) return;
                    if (!Boolean.TRUE.equals(success)) {
                        Msg.err(online, "The teleport was blocked.");
                        return;
                    }
                    lastLocation.put(uuid, from);
                    startCooldown(online, kind);
                    if (onArrive != null) onArrive.run();
                }));
    }

    /** Where {@code /back} would take the player, or null. */
    public Location lastLocation(UUID uuid) {
        Location l = lastLocation.get(uuid);
        return l == null ? null : l.clone();
    }

    /** Worlds listed under {@code gameplay.teleport.blocked-worlds}: no player teleport may end there. */
    public static final String PERM_BYPASS_WORLDS = "minecord.teleport.bypass-worlds";

    private boolean blockedWorld(String world) {
        for (String w : config.strings("teleport.blocked-worlds")) if (w.equalsIgnoreCase(world)) return true;
        return false;
    }

    public boolean hasPending(UUID uuid) {
        return pending.containsKey(uuid);
    }

    /** Cancels a waiting teleport. {@code reason} is shown to the player when not null. Returns whether one was waiting. */
    public boolean cancel(Player player, String reason) {
        Pending p = pending.remove(player.getUniqueId());
        if (p == null) return false;
        p.task().cancel();
        if (reason != null) Msg.err(player, "Teleport cancelled: " + reason);
        return true;
    }

    /** Stops every waiting teleport (plugin shutdown). */
    public void shutdown() {
        for (Pending p : pending.values()) p.task().cancel();
        pending.clear();
    }

    // ---- events

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onMove(PlayerMoveEvent event) {
        if (!config.cancelOnMove() || pending.isEmpty()) return;
        Pending p = pending.get(event.getPlayer().getUniqueId());
        if (p == null || event.getTo() == null) return;
        Location origin = p.origin();
        Location to = event.getTo();
        if (origin.getBlockX() != to.getBlockX() || origin.getBlockY() != to.getBlockY()
                || origin.getBlockZ() != to.getBlockZ() || origin.getWorld() != to.getWorld()) {
            cancel(event.getPlayer(), "you moved.");
        }
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onDamage(EntityDamageEvent event) {
        if (!config.cancelOnDamage() || pending.isEmpty()) return;
        if (event.getEntity() instanceof Player player && event.getFinalDamage() > 0) {
            cancel(player, "you took damage.");
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        cancel(player, null);
        if (player.hasPermission(PERM_BACK_DEATH)) lastLocation.put(player.getUniqueId(), player.getLocation().clone());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        cancel(event.getPlayer(), null);
        UUID uuid = event.getPlayer().getUniqueId();
        lastLocation.remove(uuid);
        cooldowns.clear(uuid);
    }
}
