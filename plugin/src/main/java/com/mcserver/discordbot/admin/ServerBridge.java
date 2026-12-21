package com.mcserver.discordbot.admin;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * The one way JDA threads touch the Bukkit API: hop to the main thread, wait (briefly) for the answer.
 * Never call Bukkit directly from a command body; wrap it in {@link #callSyncBlocking}.
 */
public final class ServerBridge {

    public static final long TIMEOUT_SECONDS = 5;

    /** The server did not answer in time, or the work threw. The cause is logged, not shown to users. */
    public static final class ServerCallException extends RuntimeException {
        public ServerCallException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private final JavaPlugin plugin;

    public ServerBridge(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /** Runs {@code work} on the main thread. The future fails with a TimeoutException after 5 s. */
    public <T> CompletableFuture<T> callSync(Supplier<T> work) {
        CompletableFuture<T> future = new CompletableFuture<>();
        if (Bukkit.isPrimaryThread()) {
            try {
                future.complete(work.get());
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
            return future;
        }
        try {
            Bukkit.getScheduler().runTask(plugin, () -> {
                try {
                    future.complete(work.get());
                } catch (Throwable t) {
                    future.completeExceptionally(t);
                }
            });
        } catch (RuntimeException e) { // plugin disabled mid-call
            future.completeExceptionally(e);
        }
        return future.orTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    /**
     * For command bodies (they run on JDA threads, so waiting a tick or two is fine).
     * Never call this from the main thread's own scheduler callbacks that could be starved: it short-circuits there.
     */
    public <T> T callSyncBlocking(Supplier<T> work) {
        if (Bukkit.isPrimaryThread()) return work.get();
        try {
            return callSync(work).get(TIMEOUT_SECONDS + 1, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServerCallException("Interrupted while waiting for the server thread", e);
        } catch (ExecutionException | TimeoutException e) {
            plugin.getLogger().warning("Server call failed: " + e);
            throw new ServerCallException("Server call failed", e);
        }
    }
}
