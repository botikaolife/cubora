package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.db.Database;

import java.util.List;

/** Notification choices and the queue of messages still to be sent. Blocking. */
public final class NotifyStore {

    /** Quiet hours are UTC hours, null when not set. */
    public record Settings(boolean offlineOnly, Integer quietFrom, Integer quietTo) {
        public static final Settings DEFAULT = new Settings(true, null, null);
    }

    public record Queued(long id, String discordId, String body, int attempts) { }

    private final Database db;

    public NotifyStore(Database db) {
        this.db = db;
    }

    /** The player's own choice, or null when they never chose. */
    public Boolean choice(String discordId, NotifyKind kind) {
        return db.queryOne("SELECT enabled FROM dc_notify_prefs WHERE discord_id = ? AND kind = ?", r -> r.getInt(1) == 1, discordId, kind.name());
    }

    public void choose(String discordId, NotifyKind kind, boolean on) {
        db.update("INSERT INTO dc_notify_prefs(discord_id, kind, enabled) VALUES (?, ?, ?)"
                + " ON CONFLICT(discord_id, kind) DO UPDATE SET enabled = excluded.enabled", discordId, kind.name(), on);
    }

    public Settings settings(String discordId) {
        Settings s = db.queryOne("SELECT offline_only, quiet_from, quiet_to FROM dc_notify_settings WHERE discord_id = ?", r -> {
            int from = r.getInt(2);
            Integer quietFrom = r.wasNull() ? null : (Integer) from;
            int to = r.getInt(3);
            Integer quietTo = r.wasNull() ? null : (Integer) to; // wasNull speaks of the column read last
            return new Settings(r.getInt(1) == 1, quietFrom, quietTo);
        }, discordId);
        return s == null ? Settings.DEFAULT : s;
    }

    public void saveSettings(String discordId, Settings s) {
        db.update("INSERT INTO dc_notify_settings(discord_id, offline_only, quiet_from, quiet_to) VALUES (?, ?, ?, ?)"
                        + " ON CONFLICT(discord_id) DO UPDATE SET offline_only = excluded.offline_only, quiet_from = excluded.quiet_from, quiet_to = excluded.quiet_to",
                discordId, s.offlineOnly(), s.quietFrom(), s.quietTo());
    }

    /** Queues a message once per {@code dedupe} key. */
    public boolean enqueue(String discordId, NotifyKind kind, String dedupe, String body, long now) {
        return db.update("INSERT OR IGNORE INTO dc_notify_queue(discord_id, kind, dedupe, body, created_at) VALUES (?, ?, ?, ?, ?)",
                discordId, kind.name(), dedupe, body, now) > 0;
    }

    public List<String> waitingUsers() {
        return db.query("SELECT discord_id FROM dc_notify_queue WHERE sent_at IS NULL GROUP BY discord_id ORDER BY MIN(id)", r -> r.getString(1));
    }

    public List<Queued> waiting(String discordId, int limit) {
        return db.query("SELECT id, discord_id, body, attempts FROM dc_notify_queue WHERE discord_id = ? AND sent_at IS NULL ORDER BY id LIMIT ?",
                r -> new Queued(r.getLong(1), r.getString(2), r.getString(3), r.getInt(4)), discordId, limit);
    }

    public void sent(List<Queued> rows, long now) {
        db.transaction(() -> {
            for (Queued q : rows) db.update("UPDATE dc_notify_queue SET sent_at = ? WHERE id = ?", now, q.id());
        });
    }

    /** Counts a failed try; after the third the message is given up. */
    public void failed(List<Queued> rows, long now) {
        db.transaction(() -> {
            for (Queued q : rows) {
                db.update("UPDATE dc_notify_queue SET attempts = attempts + 1, sent_at = CASE WHEN attempts >= 2 THEN ? ELSE NULL END WHERE id = ?", now, q.id());
            }
        });
    }

    /** Drops messages that waited more than three days and keeps sent ones a week, so nothing is told twice. */
    public void prune(long now) {
        db.update("DELETE FROM dc_notify_queue WHERE (sent_at IS NULL AND created_at < ?) OR created_at < ?", now - 3 * 86_400L, now - 7 * 86_400L);
    }

    public void clear(String discordId) {
        db.update("UPDATE dc_notify_queue SET sent_at = created_at WHERE discord_id = ? AND sent_at IS NULL", discordId);
    }
}
