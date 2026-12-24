package com.mcserver.discordbot.setup;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The locked channels under the address: the Minecraft version, and how many are playing or "Offline".
 *
 * Discord allows two new names for a channel in ten minutes. The number is therefore written at most once in ten minutes,
 * which keeps the second one free for "Offline" when the server stops. A server that crashes keeps its last number.
 */
public final class ServerCounter {

    static final long PAUSE_MILLIS = TimeUnit.MINUTES.toMillis(10);
    static final String OFFLINE = "🔴 Offline";

    /** @param max the most players the server takes */
    public record Now(int online, int max, String version) { }

    private final Supplier<JDA> jda;
    private final SetupService service;
    private final Predicate<String> on;
    private final Supplier<Now> now;
    private final Consumer<String> warn;
    private final Map<String, Long> renamed = new ConcurrentHashMap<>();
    private volatile boolean stopped;

    /** @param on whether status boards are on in this Discord server */
    public ServerCounter(Supplier<JDA> jda, SetupService service, Predicate<String> on, Supplier<Now> now, Consumer<String> warn) {
        this.jda = jda;
        this.service = service;
        this.on = on;
        this.now = now;
        this.warn = warn;
    }

    static String playing(int online, int max) {
        return "🟢 Playing: " + online + "/" + max;
    }

    static String version(String version) {
        return "🧩 Version: " + version;
    }

    /** Timer thread. */
    public synchronized void tick() {
        JDA bot = jda.get();
        if (stopped || bot == null || bot.getStatus() != JDA.Status.CONNECTED) return;
        Now current = null;
        for (Guild guild : bot.getGuilds()) {
            String id = guild.getId();
            if (!service.isConfigured(id) || !on.test(id)) continue;
            if (current == null) current = now.get();
            if (current == null) return;
            try {
                if (current.version() != null) ServerAddress.locked(guild, service, SetupService.VERSION_CHANNEL, version(current.version()), 1);
                long time = System.currentTimeMillis();
                if (time - renamed.getOrDefault(id, 0L) < PAUSE_MILLIS) continue;
                if (ServerAddress.locked(guild, service, SetupService.PLAYERS_CHANNEL, playing(current.online(), current.max()), 2)) renamed.put(id, time);
            } catch (RuntimeException e) {
                warn.accept("Could not show the player count in " + guild.getName() + ": " + e.getMessage());
            }
        }
    }

    /** The server stops: says so before the bot leaves, and waits a moment for Discord. */
    public void offline() {
        stopped = true;
        JDA bot = jda.get();
        if (bot == null || bot.getStatus() != JDA.Status.CONNECTED) return;
        List<CompletableFuture<Void>> sent = new ArrayList<>();
        for (Guild guild : bot.getGuilds()) {
            String id = service.infoChannel(guild.getId(), SetupService.PLAYERS_CHANNEL);
            VoiceChannel channel = id.isBlank() ? null : guild.getVoiceChannelById(id);
            // Not queued when Discord says to wait: the bot is gone by then.
            if (channel != null) sent.add(channel.getManager().setName(OFFLINE).submit(false));
        }
        try {
            CompletableFuture.allOf(sent.toArray(CompletableFuture[]::new)).get(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            warn.accept("Discord did not take \"Offline\" for the player count: " + e.getMessage());
        }
    }
}
