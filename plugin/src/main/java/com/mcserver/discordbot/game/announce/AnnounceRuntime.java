package com.mcserver.discordbot.game.announce;

import com.mcserver.discordbot.game.GameConfig;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.Collection;
import java.util.Random;

/**
 * What keeps the announcements going while their module is on: it gives {@link AnnounceService} the config values
 * and sends one message every interval. Everything runs on the main thread (the timer, the permission and world
 * checks, the sends); nothing touches the database. Switching the module off cancels the timer and nothing else.
 */
public final class AnnounceRuntime {

    private static final long TICKS_PER_SECOND = 20L;

    private final Plugin plugin;
    private final GameConfig config;
    private final AnnounceService service;
    private final Random random = new Random();
    private BukkitTask task;      // main thread only; null while the module is off
    private int scheduledSeconds; // the interval the running task was started with

    public AnnounceRuntime(Plugin plugin, GameConfig config, AnnounceService service) {
        this.plugin = plugin;
        this.config = config;
        this.service = service;
    }

    /** Module switched on: read the config and start the timer. */
    public void start() {
        stop();
        applyConfig();
        schedule();
    }

    /** Module switched off: stop the timer. */
    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    /** {@code /minecord reload}: read the config again and restart the timer if the interval changed. */
    public void reload() {
        if (task == null) return; // module off: start() reads the config when it is switched on
        applyConfig();
        if (service.settings().intervalSeconds() != scheduledSeconds) {
            stop();
            schedule();
        }
    }

    /**
     * Sends the next announcement now, to the players who may see it, and returns true. Returns false, and sends
     * nothing, when nobody is online, no message is set or nobody online may see any. Used by the timer and by
     * {@code /announcements now}; main thread only.
     */
    public boolean sendNext() {
        Collection<? extends Player> players = Bukkit.getOnlinePlayers();
        if (players.isEmpty()) return false;
        Announcement chosen = service.next(random::nextInt, candidate -> players.stream().anyMatch(p -> sees(candidate, p)));
        if (chosen == null) return false;
        int online = players.size();
        int max = Bukkit.getMaxPlayers();
        for (Player p : players) {
            if (sees(chosen, p)) p.sendMessage(AnnounceRules.render(chosen, p.getName(), online, max, p.getWorld().getName()));
        }
        return true;
    }

    private static boolean sees(Announcement a, Player p) {
        return AnnounceRules.canSee(a, p.getWorld().getName(), p::hasPermission);
    }

    private void applyConfig() {
        AnnounceService.Configured read = service.configure(config.announcementMessages(),
                config.announcementIntervalSeconds(), config.announcementMode());
        for (String line : AnnounceView.problemLines(read.problems())) plugin.getLogger().warning(line);
    }

    private void schedule() {
        scheduledSeconds = service.settings().intervalSeconds();
        long ticks = scheduledSeconds * TICKS_PER_SECOND;
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, ticks, ticks);
    }

    private void tick() {
        try {
            sendNext();
        } catch (RuntimeException e) {
            // One bad send must not stop the timer: log it and wait for the next interval.
            plugin.getLogger().log(java.util.logging.Level.WARNING, "Could not send an announcement", e);
        }
    }
}
