package com.mcserver.discordbot.bridge;

/**
 * The switchable directions of the chat bridge. Each one is a boolean in the shared settings model;
 * the old config.yml path stays as the fallback so existing servers keep their choice. Pure.
 */
public enum BridgeEvent {
    CHAT("chat", "bridge.chat", "bridge.minecraft-to-discord.chat", "Send Minecraft chat to Discord."),
    JOIN_QUIT("join-quit", "bridge.join-quit", "bridge.minecraft-to-discord.join-quit", "Send joins and leaves to Discord."),
    DEATHS("deaths", "bridge.deaths", "bridge.minecraft-to-discord.deaths", "Send death messages to Discord."),
    ADVANCEMENTS("advancements", "bridge.advancements", "bridge.minecraft-to-discord.advancements",
            "Send announced advancements to Discord."),
    SERVER("server", "bridge.server", "bridge.minecraft-to-discord.server",
            "Post a notice when the server starts and stops."),
    FROM_DISCORD("discord", "bridge.discord-to-minecraft", "bridge.discord-to-minecraft",
            "Show Discord messages in Minecraft chat.");

    public static final String MODULE = "bridge";

    private final String label;
    private final String key;
    private final String legacyPath;
    private final String description;

    BridgeEvent(String label, String key, String legacyPath, String description) {
        this.label = label;
        this.key = key;
        this.legacyPath = legacyPath;
        this.description = description;
    }

    /** The word used by /bridge. */
    public String label() { return label; }
    public String key() { return key; }
    public String legacyPath() { return legacyPath; }
    public String description() { return description; }

    /** Case-insensitive; null for an unknown word. */
    public static BridgeEvent byLabel(String word) {
        for (BridgeEvent e : values()) if (e.label.equalsIgnoreCase(word)) return e;
        return null;
    }
}
