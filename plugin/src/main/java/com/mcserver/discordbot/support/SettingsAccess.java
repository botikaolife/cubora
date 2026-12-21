package com.mcserver.discordbot.support;

/** The three per-server settings operations the support commands need; in the plugin it is the settings table. */
public interface SettingsAccess {
    String get(String guildId, String key);
    void set(String guildId, String key, String value);
    void remove(String guildId, String key);
}
