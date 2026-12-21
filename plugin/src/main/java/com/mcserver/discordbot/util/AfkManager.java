package com.mcserver.discordbot.util;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Tracks who's AFK per-guild so MessageListener can reply when they're pinged, and clear it when they talk again. */
public class AfkManager {

    public record AfkEntry(String reason, Instant since) { }

    private final Map<String, AfkEntry> afk = new ConcurrentHashMap<>();

    private String key(String guildId, String userId) {
        return guildId + ":" + userId;
    }

    public void setAfk(String guildId, String userId, String reason) {
        afk.put(key(guildId, userId), new AfkEntry(reason, Instant.now()));
    }

    public AfkEntry removeAfk(String guildId, String userId) {
        return afk.remove(key(guildId, userId));
    }

    public AfkEntry getAfk(String guildId, String userId) {
        return afk.get(key(guildId, userId));
    }

    public boolean isAfk(String guildId, String userId) {
        return afk.containsKey(key(guildId, userId));
    }
}
