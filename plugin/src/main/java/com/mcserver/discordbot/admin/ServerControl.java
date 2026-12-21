package com.mcserver.discordbot.admin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Countdown, then save and stop (or restart) the server. A plugin lives inside the server JVM, so
 * there is no "start": once this runs, the bot goes down with the server.
 *
 * Restart uses Spigot's restart(), which needs a restart script in spigot.yml. If there is none it
 * simply stops the server, so on hosts that auto-restart the process this behaves like a restart.
 */
public final class ServerControl {

    public enum Kind { STOP, RESTART }

    /** Even "now" waits this long so the Discord reply can go out and players see a warning. */
    public static final int MIN_SECONDS = 5;

    private final JavaPlugin plugin;
    private BukkitTask task;
    private Kind kind;
    private long endsAtMillis;

    public ServerControl(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /** False if a shutdown is already scheduled. Safe to call from any thread. */
    public synchronized boolean schedule(Kind newKind, int seconds) {
        if (task != null) return false;
        int total = Math.max(seconds, MIN_SECONDS);
        kind = newKind;
        endsAtMillis = System.currentTimeMillis() + total * 1000L;
        int[] left = {total};
        boolean[] first = {true};
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (left[0] <= 0) {
                finish();
                return;
            }
            if (first[0] || CountdownMath.shouldAnnounce(left[0])) {
                first[0] = false;
                String verb = newKind == Kind.RESTART ? "Restarting" : "Stopping";
                Bukkit.getServer().sendMessage(Component.text("[Server] " + verb + " in " + CountdownMath.format(left[0]),
                        left[0] <= 10 ? NamedTextColor.RED : NamedTextColor.YELLOW));
            }
            left[0]--;
        }, 0L, 20L);
        return true;
    }

    /** True if something was scheduled and is now cancelled. */
    public synchronized boolean cancel() {
        if (task == null) return false;
        task.cancel();
        task = null;
        kind = null;
        Bukkit.getServer().sendMessage(Component.text("[Server] Shutdown cancelled.", NamedTextColor.GREEN));
        return true;
    }

    /** e.g. "Stopping in 2m 5s", or null when nothing is scheduled. */
    public synchronized String describe() {
        if (task == null) return null;
        long seconds = Math.max(0, (endsAtMillis - System.currentTimeMillis()) / 1000);
        return (kind == Kind.RESTART ? "Restarting" : "Stopping") + " in " + CountdownMath.format(seconds);
    }

    /** Main thread only. */
    public static void saveAll() {
        Bukkit.savePlayers();
        for (World world : Bukkit.getWorlds()) {
            world.save();
        }
    }

    private void finish() {
        Kind what;
        synchronized (this) {
            what = kind;
            if (task != null) task.cancel();
            task = null;
            kind = null;
        }
        Bukkit.getServer().sendMessage(Component.text("[Server] " + (what == Kind.RESTART ? "Restarting" : "Stopping") + " now...",
                NamedTextColor.RED));
        saveAll();
        if (what == Kind.RESTART) {
            try {
                Bukkit.spigot().restart();
                return;
            } catch (Throwable t) { // missing API or script problems: fall back to a plain stop
                plugin.getLogger().warning("Restart failed (" + t + ") - stopping instead.");
            }
        }
        Bukkit.shutdown();
    }
}
