package com.mcserver.discordbot.setup;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lets one {@code /setup} build run per server at a time. Two admins pressing Build together, or one admin
 * starting a second wizard while the first still builds, would otherwise queue two builds that plan against
 * the same unfinished server.
 */
public final class GuildBuildGuard {

    private final Set<String> running = ConcurrentHashMap.newKeySet();

    /** True if the caller now owns the build for this server and must call {@link #finish}. False if one already runs. */
    public boolean tryStart(String guildId) {
        return running.add(guildId);
    }

    /** Releases the server. Safe to call twice, and for a server that never started. */
    public void finish(String guildId) {
        running.remove(guildId);
    }

    public boolean isRunning(String guildId) {
        return running.contains(guildId);
    }
}
