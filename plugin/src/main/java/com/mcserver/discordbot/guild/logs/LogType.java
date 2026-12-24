package com.mcserver.discordbot.guild.logs;

import java.util.Locale;
import java.util.Optional;

/** The kinds of server log; each one is switched per server with {@code /logs toggle}. */
public enum LogType {
    MESSAGES("messages", "Deleted and edited messages"),
    MEMBERS("members", "Joins, leaves and nickname changes"),
    ROLES("roles", "Roles added to or removed from members"),
    CHANNELS("channels", "Channels created or deleted"),
    VOICE("voice", "Voice joins, leaves and moves"),
    MODERATION("moderation", "Bans and unbans"),
    BOT("bot", "Staff actions taken through the bot"),
    SERVER("server", "Changes to this Discord server: roles, names, timeouts"),
    GAME("game", "Minecraft: joins, deaths, advancements, kicks, game mode and world changes"),
    COMMANDS("commands", "Commands typed in Minecraft and on the console");

    private final String key;
    private final String description;

    LogType(String key, String description) {
        this.key = key;
        this.description = description;
    }

    public String key() { return key; }

    public String description() { return description; }

    public String settingKey() { return "logs." + key; }

    public static Optional<LogType> byKey(String key) {
        if (key == null) return Optional.empty();
        String wanted = key.trim().toLowerCase(Locale.ROOT);
        for (LogType t : values()) if (t.key.equals(wanted)) return Optional.of(t);
        return Optional.empty();
    }
}
