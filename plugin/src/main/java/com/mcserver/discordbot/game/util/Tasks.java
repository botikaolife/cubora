package com.mcserver.discordbot.game.util;

import com.mcserver.discordbot.db.Database;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** Small helper for the "read on the database thread, answer on the main thread" pattern. */
public final class Tasks {

    private Tasks() { }

    /** Runs {@code work} on the database thread and hands its result to {@code then} on the main thread. */
    public static <T> void db(Plugin plugin, Database db, Supplier<T> work, Consumer<T> then) {
        db.async(() -> {
            T result;
            try {
                result = work.get();
            } catch (RuntimeException e) {
                plugin.getLogger().warning("Database task failed: " + e.getMessage());
                result = null;
            }
            T finalResult = result;
            sync(plugin, () -> then.accept(finalResult));
        });
    }

    /** Runs on the main thread; silently dropped while the plugin is shutting down. */
    public static void sync(Plugin plugin, Runnable task) {
        if (!plugin.isEnabled()) return;
        try {
            Bukkit.getScheduler().runTask(plugin, task);
        } catch (IllegalStateException ignored) {
            // shutting down
        }
    }
}
