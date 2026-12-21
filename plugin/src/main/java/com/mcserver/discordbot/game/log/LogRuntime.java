package com.mcserver.discordbot.game.log;

import com.mcserver.discordbot.game.GameConfig;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * What keeps the activity log running while its module is on: it gives {@link LogService} the config values, and it
 * removes rows older than the retention age once at start, every {@link LogRules#PRUNE_INTERVAL_HOURS} hours and
 * again after {@code /minecord reload}. All of this is on the main thread except the database work, which goes to
 * the database thread. Switching the module off stops the timer and deletes nothing.
 */
public final class LogRuntime {

    private static final long PRUNE_PERIOD_TICKS = LogRules.PRUNE_INTERVAL_HOURS * 3600L * 20L;

    private final Plugin plugin;
    private final Consumer<Runnable> databaseThread;
    private final GameConfig config;
    private final LogService log;
    private BukkitTask pruneTask; // main thread only; null while the module is off

    public LogRuntime(Plugin plugin, Consumer<Runnable> databaseThread, GameConfig config, LogService log) {
        this.plugin = plugin;
        this.databaseThread = databaseThread;
        this.config = config;
        this.log = log;
    }

    /** Module switched on: read the config, remove old rows now and then on a timer. */
    public void start() {
        applyConfig();
        pruneNow();
        pruneTask = Bukkit.getScheduler().runTaskTimer(plugin, this::pruneNow, PRUNE_PERIOD_TICKS, PRUNE_PERIOD_TICKS);
    }

    /** Module switched off: stop the timer. Rows stay. */
    public void stop() {
        if (pruneTask != null) {
            pruneTask.cancel();
            pruneTask = null;
        }
    }

    /** {@code /minecord reload}: apply the new values and remove rows a shorter retention has made too old. */
    public void reload() {
        if (pruneTask == null) return; // module off: start() reads the config when it is switched on
        applyConfig();
        pruneNow();
    }

    private void applyConfig() {
        List<String> unknown = log.configure(config.activityKinds(), config.activityPrivateCommands(),
                config.activityRetentionDays());
        for (String word : unknown) plugin.getLogger().warning(LogView.unknownKindWarning(word));
    }

    private void pruneNow() {
        databaseThread.accept(() -> {
            try {
                int removed = log.prune();
                if (removed > 0) plugin.getLogger().info("Activity log: removed " + removed + " row(s) older than "
                        + log.settings().retentionDays() + " day(s).");
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.WARNING, "Could not remove old rows from the activity log", e);
            }
        });
    }
}
