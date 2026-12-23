package com.mcserver.discordbot.guild;

import com.mcserver.discordbot.db.Database;

import java.util.List;

/**
 * The audit trail of Discord-side staff actions taken through the community modules (a ticket claimed, a giveaway
 * rerolled, an application decided, a module switched off). Rows are only ever added. The logs module also posts
 * each one to the server's log channel, through {@link #onRecord}.
 */
public class DiscordAudit {

    public record Entry(long id, String guildId, String actorId, String action, String target, String detail, long createdAt) { }

    public interface Sink {
        void recorded(Entry entry);
    }

    private final Database db;
    private volatile Sink sink = entry -> { };

    public DiscordAudit(Database db) {
        this.db = db;
    }

    public void onRecord(Sink sink) {
        this.sink = sink == null ? entry -> { } : sink;
    }

    /** Records an action. Detail is cut to 500 characters; ids and names only, never tokens or codes. */
    public Entry record(String guildId, String actorId, String action, String target, String detail) {
        long now = System.currentTimeMillis() / 1000;
        String cut = detail == null ? "" : detail.length() > 500 ? detail.substring(0, 500) : detail;
        String safeTarget = target == null ? "" : target;
        long[] id = new long[1];
        db.transaction(() -> {
            db.update("INSERT INTO dc_audit(guild_id, actor_id, action, target, detail, created_at) VALUES (?, ?, ?, ?, ?, ?)",
                    guildId, actorId, action, safeTarget, cut, now);
            id[0] = db.queryOne("SELECT last_insert_rowid()", r -> r.getLong(1));
        });
        Entry entry = new Entry(id[0], guildId, actorId, action, safeTarget, cut, now);
        try {
            sink.recorded(entry);
        } catch (RuntimeException ignored) {
            // Posting to the log channel is best effort; the row is already stored.
        }
        return entry;
    }

    public List<Entry> recent(String guildId, int limit) {
        return db.query("SELECT id, guild_id, actor_id, action, target, detail, created_at FROM dc_audit"
                        + " WHERE guild_id = ? ORDER BY id DESC LIMIT ?",
                r -> new Entry(r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5),
                        r.getString(6), r.getLong(7)), guildId, limit);
    }
}
