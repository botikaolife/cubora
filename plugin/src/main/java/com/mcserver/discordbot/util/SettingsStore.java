package com.mcserver.discordbot.util;

import com.mcserver.discordbot.db.Database;

import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Per-guild key/value settings (the {@code settings} table). Used for values
 * that should be changeable while the bot runs - e.g. by a future {@code /setup}
 * - with {@code config.yml} as the fallback.
 */
public class SettingsStore {

    private final Database db;

    public SettingsStore(Database db) {
        this.db = db;
    }

    /** The stored value, or null if the guild has none for this key. */
    public String get(String guildId, String key) {
        return db.queryOne("SELECT value FROM settings WHERE guild_id = ? AND key = ?",
                row -> row.getString(1), guildId, key);
    }

    public String get(String guildId, String key, String defaultValue) {
        String value = get(guildId, key);
        return value == null ? defaultValue : value;
    }

    public void set(String guildId, String key, String value) {
        db.update("INSERT INTO settings(guild_id, key, value) VALUES (?, ?, ?)"
                        + " ON CONFLICT(guild_id, key) DO UPDATE SET value = excluded.value",
                guildId, key, value);
    }

    /** Any guild's non-blank value for this key (for settings that are global to the plugin), or null. */
    public String findAny(String key) {
        return db.queryOne("SELECT value FROM settings WHERE key = ? AND value <> '' LIMIT 1",
                row -> row.getString(1), key);
    }

    /** Every guild's non-blank value for this key. */
    public java.util.List<String> findAll(String key) {
        return db.query("SELECT value FROM settings WHERE key = ? AND value <> '' ORDER BY guild_id", row -> row.getString(1), key);
    }

    /** Deletes this key for every guild except {@code keepGuildId}. */
    public void removeOthers(String key, String keepGuildId) {
        db.update("DELETE FROM settings WHERE key = ? AND guild_id <> ?", key, keepGuildId);
    }

    /** True if this guild has any stored setting at all (used to tell a fresh server from one that was set up by hand). */
    public boolean hasAny(String guildId) {
        return db.queryOne("SELECT 1 FROM settings WHERE guild_id = ? LIMIT 1", row -> row.getInt(1), guildId) != null;
    }

    public void remove(String guildId, String key) {
        db.update("DELETE FROM settings WHERE guild_id = ? AND key = ?", guildId, key);
    }

    /**
     * A lookup for commands: the guild's stored value if it has one, otherwise
     * whatever {@code fallback} (normally the config.yml value) returns. Because
     * it is evaluated on every call, changes apply without a restart.
     */
    public Function<String, String> resolver(String key, Supplier<String> fallback) {
        return guildId -> {
            String stored = get(guildId, key);
            return (stored == null || stored.isBlank()) ? fallback.get() : stored;
        };
    }
}
