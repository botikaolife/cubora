package com.mcserver.discordbot.guild;

import com.mcserver.discordbot.settings.ModuleLifecycle;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * The timer thread of the community modules (giveaway ends, event reminders, status boards, retention). It is not
 * the Bukkit scheduler: nothing run here may touch Bukkit objects. A task belongs to a module and only runs while
 * that module runs; a task that throws is logged and runs again next time.
 */
public final class DiscordTasks {

    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "Minecord-Discord-Tasks");
        t.setDaemon(true);
        return t;
    });
    private final Consumer<String> warn;

    public DiscordTasks(Consumer<String> warn) {
        this.warn = warn;
    }

    /** A lifecycle that starts the repeating task on enable and cancels it on disable. */
    public ModuleLifecycle repeating(String name, long periodSeconds, Runnable work) {
        return new ModuleLifecycle() {
            private ScheduledFuture<?> future;

            @Override
            public synchronized void enable() {
                if (future != null) return;
                future = executor.scheduleWithFixedDelay(() -> {
                    try {
                        work.run();
                    } catch (RuntimeException e) {
                        warn.accept(name + " task failed: " + e);
                    }
                }, Math.min(10, periodSeconds), periodSeconds, TimeUnit.SECONDS);
            }

            @Override
            public synchronized void disable() {
                if (future != null) future.cancel(false);
                future = null;
            }
        };
    }

    /** Runs once, soon, on the timer thread. */
    public void later(long delaySeconds, Runnable work) {
        try {
            executor.schedule(() -> {
                try {
                    work.run();
                } catch (RuntimeException e) {
                    warn.accept("Delayed task failed: " + e);
                }
            }, delaySeconds, TimeUnit.SECONDS);
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            // Shutting down.
        }
    }

    public void shutdown() {
        executor.shutdownNow();
    }

    /** Combines several lifecycles into one, enabled in order and disabled in reverse. */
    public static ModuleLifecycle all(ModuleLifecycle... parts) {
        List<ModuleLifecycle> list = new ArrayList<>(List.of(parts));
        return new ModuleLifecycle() {
            @Override public void enable() throws Exception {
                for (ModuleLifecycle part : list) part.enable();
            }

            @Override public void disable() throws Exception {
                for (int i = list.size() - 1; i >= 0; i--) list.get(i).disable();
            }
        };
    }
}
