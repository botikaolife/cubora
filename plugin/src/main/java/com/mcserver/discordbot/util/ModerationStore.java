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
    private volatile java.util.function.Consumer<Case> onCase = c -> { };
    private volatile java.util.function.Consumer<Action> onAction = a -> { };

    /**
     * An action with who did it, for moderation sync. {@code moderatorId} is null for automatic actions (AutoMod);
     * {@code seconds} is the length of a mute, null for everything else.
     */
    public record Action(String guildId, String userId, String type, String reason, String moderatorId, Long seconds) { }

    /** One moderation action, as {@code /case} shows it. The id is the case number. */
    public record Case(long id, String guildId, String userId, String type, String reason, String moderator,
                       String createdAt, boolean revoked) { }

    public ModerationStore(Database db) {
        this.db = db;
    }

    /** Called after every new case (the cases module posts it to the mod-log channel). Best effort. */
    public void onCase(java.util.function.Consumer<Case> listener) {
        this.onCase = listener == null ? c -> { } : listener;
    }

    /** Called after every new action (moderation sync mirrors some of them). Best effort. */
    public void onAction(java.util.function.Consumer<Action> listener) {
        this.onAction = listener == null ? a -> { } : listener;
    }

    /** {@link #addEntry(String, String, String, String, String)} for an action taken by a known moderator. */
    public List<Map<?, ?>> addEntry(String guildId, String userId, String type, String reason, String moderatorName,
                                    String moderatorId, Long seconds) {
        List<Map<?, ?>> history = addEntry(guildId, userId, type, reason, moderatorName);
        try {
            onAction.accept(new Action(guildId, userId, type, reason, moderatorId, seconds));
        } catch (RuntimeException ignored) {
            // The case is stored; mirroring it is best effort.
        }
        return history;
    }

    /** Records an action and returns the user's full (non-revoked) history including it. */
    public synchronized List<Map<?, ?>> addEntry(String guildId, String userId, String type, String reason, String moderatorName) {
        String now = Instant.now().toString();
        long[] id = new long[1];
        db.transaction(() -> {
            db.update("INSERT INTO mod_actions(guild_id, user_id, type, reason, moderator, created_at) VALUES (?, ?, ?, ?, ?, ?)",
                    guildId, userId, type, reason, moderatorName, now);
            id[0] = db.queryOne("SELECT last_insert_rowid()", r -> r.getLong(1));
        });
        try {
            onCase.accept(new Case(id[0], guildId, userId, type, reason, moderatorName, now, false));
        } catch (RuntimeException ignored) {
            // The case is stored; posting it is best effort.
        }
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

    /** A case by number, only from this server. */
    public Case getCase(String guildId, long id) {
        return db.queryOne("SELECT id, guild_id, user_id, type, reason, moderator, created_at, revoked FROM mod_actions"
                + " WHERE guild_id = ? AND id = ?", ModerationStore::toCase, guildId, id);
    }

    /** The newest cases of a server, or of one member when {@code userId} is not null, newest first. */
    public List<Case> recentCases(String guildId, String userId, int limit) {
        if (userId == null) {
            return db.query("SELECT id, guild_id, user_id, type, reason, moderator, created_at, revoked FROM mod_actions"
                    + " WHERE guild_id = ? ORDER BY id DESC LIMIT ?", ModerationStore::toCase, guildId, limit);
        }
        return db.query("SELECT id, guild_id, user_id, type, reason, moderator, created_at, revoked FROM mod_actions"
                + " WHERE guild_id = ? AND user_id = ? ORDER BY id DESC LIMIT ?", ModerationStore::toCase, guildId, userId, limit);
    }

    /** Changes a case reason. The old reason is kept by the caller as a case note. */
    public boolean updateReason(String guildId, long id, String reason) {
        return db.update("UPDATE mod_actions SET reason = ? WHERE guild_id = ? AND id = ?", reason, guildId, id) > 0;
    }

    private static Case toCase(java.sql.ResultSet r) throws java.sql.SQLException {
        return new Case(r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getString(6),
                r.getString(7), r.getInt(8) == 1);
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
