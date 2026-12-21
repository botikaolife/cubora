package com.mcserver.discordbot.guild.logs;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The last few thousand messages, in memory only, so a deleted or edited message can be logged with what it said.
 * Discord does not send the old text with a delete. Nothing is written to disk; a restart forgets everything.
 */
public final class MessageCache {

    public record Cached(String guildId, String channelId, String authorId, String content) { }

    public static final int MAX_CONTENT = 1000;

    private final int capacity;
    private final Map<String, Cached> messages;

    public MessageCache(int capacity) {
        this.capacity = capacity;
        this.messages = new LinkedHashMap<>(16, 0.75f, false) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Cached> eldest) {
                return size() > MessageCache.this.capacity;
            }
        };
    }

    public synchronized void put(String messageId, String guildId, String channelId, String authorId, String content) {
        String cut = content == null ? "" : content.length() > MAX_CONTENT ? content.substring(0, MAX_CONTENT) : content;
        messages.put(messageId, new Cached(guildId, channelId, authorId, cut));
    }

    public synchronized Cached get(String messageId) {
        return messages.get(messageId);
    }

    public synchronized Cached remove(String messageId) {
        return messages.remove(messageId);
    }

    public synchronized int size() {
        return messages.size();
    }
}
