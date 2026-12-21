package com.mcserver.discordbot.game.log;

import com.mcserver.discordbot.game.mod.ModRules;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Writes {@link LogService} rows for what players do: join, quit, death and typed commands. It only reads events:
 * what is kept, what a private command hides and how long rows stay are decided by {@link LogService} and
 * {@link LogRules}.
 *
 * <p>Every handler runs at {@code MONITOR} so it sees the outcome and changes nothing. It asks
 * {@link LogService#enabled} on the main thread first, so an event that is switched off costs nothing, copies what
 * it needs (name, place, text) while still on the main thread, and hands the write to the database thread, so no
 * event ever waits for the disk. The database thread is one queue, so rows are written in the order the events
 * happened. A command another plugin cancelled is not logged ({@code ignoreCancelled}), because it did not run.
 *
 * <p>The database thread is passed in as {@code databaseThread} (the plugin gives it {@code Database::async}), which
 * also lets a test run the writes directly.
 *
 * <p>A failed write is caught on the database thread and named in the console, at most once a minute, because a
 * log that stops writing without a word is worse than a noisy one, and a broken disk must not fill the console.
 */
public final class LogListener implements Listener {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static final UUID WARN_KEY = new UUID(0L, 0L);
    private static final long WARN_GAP_MILLIS = 60_000L;

    private final Plugin plugin;
    private final Consumer<Runnable> databaseThread;
    private final LogService log;
    private final ModRules.Throttle warnings = new ModRules.Throttle(WARN_GAP_MILLIS);

    public LogListener(Plugin plugin, Consumer<Runnable> databaseThread, LogService log) {
        this.plugin = plugin;
        this.databaseThread = databaseThread;
        this.log = log;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        if (!log.enabled(LogKind.JOIN)) return;
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        String name = player.getName();
        LogService.Place place = placeOf(player.getLocation());
        queue(() -> log.recordJoin(id, name, place));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        if (!log.enabled(LogKind.QUIT)) return;
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        String name = player.getName();
        LogService.Place place = placeOf(player.getLocation());
        queue(() -> log.recordQuit(id, name, place));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        if (!log.enabled(LogKind.DEATH)) return;
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        String name = player.getName();
        LogService.Place place = placeOf(player.getLocation());
        Component message = event.deathMessage(); // null when a plugin removed it
        String text = message == null ? null : PLAIN.serialize(message);
        queue(() -> log.recordDeath(id, name, text, place));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (!log.enabled(LogKind.COMMAND)) return;
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        String name = player.getName();
        LogService.Place place = placeOf(player.getLocation());
        String line = event.getMessage();
        queue(() -> log.recordCommand(id, name, line, place));
    }

    /** The block the player stands in, or null when the location has no world (the row then has no place). */
    private static LogService.Place placeOf(Location at) {
        World world = at.getWorld();
        if (world == null || world.getName().isBlank()) return null;
        return new LogService.Place(world.getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ());
    }

    private void queue(Runnable write) {
        databaseThread.accept(() -> {
            try {
                write.run();
            } catch (RuntimeException e) {
                if (warnings.ready(WARN_KEY, System.currentTimeMillis())) {
                    plugin.getLogger().log(Level.WARNING, "Could not write to the activity log; this message repeats at most "
                            + "once a minute", e);
                }
            }
        });
    }
}
