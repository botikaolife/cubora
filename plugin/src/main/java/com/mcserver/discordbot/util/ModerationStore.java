package com.mcserver.discordbot.util;

import com.mcserver.discordbot.db.Database;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Persists every moderation action (warn, kick, ban, mute, softban, massban, ...)
 * to the {@code mod_actions} table, keyed per guild/user, so `!modlogs` can show
 * a full history and `!warnings`/`!clearwarns` can filter to just the WARN type.
 *
 * Clearing warnings marks them revoked instead of deleting them: they vanish
 * from `!modlogs`/`!warnings` (as before) but the audit trail stays in the
 * database.
 *
 * Entries are returned as maps with the keys {@code type}, {@code reason},
 * {@code moderator} and {@code date} (ISO-8601), oldest first.
 */
public class ModerationStore {

    private final Database db;

    public ModerationStore(Database db) {
        this.db = db;
    }

    /** Records an action and returns the user's full (non-revoked) history including it. */
    public synchronized List<Map<?, ?>> addEntry(String guildId, String userId, String type, String reason, String moderatorName) {
        db.update("INSERT INTO mod_actions(guild_id, user_id, type, reason, moderator, created_at) VALUES (?, ?, ?, ?, ?, ?)",
                guildId, userId, type, reason, moderatorName, Instant.now().toString());
        return getEntries(guildId, userId);
    }

    public List<Map<?, ?>> getEntries(String guildId, String userId) {
        return db.query("SELECT type, reason, moderator, created_at FROM mod_actions"
                        + " WHERE guild_id = ? AND user_id = ? AND revoked = 0 ORDER BY id",
                ModerationStore::toEntry, guildId, userId);
    }

    public List<Map<?, ?>> getEntriesByType(String guildId, String userId, String type) {
        return db.query("SELECT type, reason, moderator, created_at FROM mod_actions"
                        + " WHERE guild_id = ? AND user_id = ? AND revoked = 0 AND type = ? COLLATE NOCASE ORDER BY id",
                ModerationStore::toEntry, guildId, userId, type);
    }

    /** Revokes all entries of the given type for a user. Returns how many were revoked. */
    public synchronized int clearEntriesByType(String guildId, String userId, String type) {
        return db.update("UPDATE mod_actions SET revoked = 1"
                        + " WHERE guild_id = ? AND user_id = ? AND revoked = 0 AND type = ? COLLATE NOCASE",
                guildId, userId, type);
    }

    private static Map<?, ?> toEntry(java.sql.ResultSet row) throws java.sql.SQLException {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("type", row.getString("type"));
        entry.put("reason", row.getString("reason"));
        entry.put("moderator", row.getString("moderator"));
        entry.put("date", row.getString("created_at"));
        return entry;
    }
}
