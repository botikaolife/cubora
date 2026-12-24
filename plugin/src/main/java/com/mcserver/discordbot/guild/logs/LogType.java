package com.mcserver.discordbot.guild.logs;

import java.util.Locale;
import java.util.Optional;

/** The kinds of server log; each one is switched per server with {@code /logs toggle}. */
public enum LogType {
    MESSAGES("messages", "Deleted and edited messages", true),
    MEMBERS("members", "Joins, leaves and nickname changes", true),
    ROLES("roles", "Roles added to or removed from members", true),
    CHANNELS("channels", "Channels created or deleted", true),
    VOICE("voice", "Voice joins, leaves and moves", true),
    MODERATION("moderation", "Bans and unbans", true),
    BOT("bot", "Staff actions taken through the bot", true),
    SERVER("server", "Changes to this Discord server: roles, names, timeouts", true),
    OPERATORS("operators", "Minecraft: who made someone operator, banned, kicked, changed the whitelist or a game mode", true),
    /** Off at first: the console of the server shows these already. */
    GAME("game", "Minecraft: joins, deaths, advancements and world changes", false),
    COMMANDS("commands", "Minecraft: every command anyone types", false);

    private final String key;
    private final String description;
    private final boolean on;

    LogType(String key, String description, boolean on) {
        this.key = key;
        this.description = description;
        this.on = on;
    }

    public String key() { return key; }

    public String description() { return description; }

    /** Whether it is logged while nobody chose. */
    public boolean on() { return on; }

    public String settingKey() { return "logs." + key; }

    public static Optional<LogType> byKey(String key) {
        if (key == null) return Optional.empty();
        String wanted = key.trim().toLowerCase(Locale.ROOT);
        for (LogType t : values()) if (t.key.equals(wanted)) return Optional.of(t);
        return Optional.empty();
    }
}
