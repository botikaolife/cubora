package com.mcserver.discordbot.guild.suggest;

import com.mcserver.discordbot.db.Database;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;

/** Numbered suggestions and staff decisions ({@code dc_suggestions}). */
public class SuggestionStore {

    public enum Status {
        OPEN("Open"), APPROVED("Approved"), DENIED("Denied"), CONSIDERING("Under consideration"), IMPLEMENTED("Implemented");

        private final String label;

        Status(String label) {
            this.label = label;
        }

        public String label() { return label; }

        public static Status parse(String raw) {
            if (raw == null) return null;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }

    public record Suggestion(long id, String guildId, String channelId, String messageId, String authorId, String text,
                             Status status, String decidedBy, String reason, long createdAt) { }

    private final Database db;

    public SuggestionStore(Database db) {
        this.db = db;
    }

    public long create(String guildId, String channelId, String messageId, String authorId, String text) {
        long[] id = new long[1];
        db.transaction(() -> {
            db.update("INSERT INTO dc_suggestions(guild_id, channel_id, message_id, author_id, text, status, created_at)"
                    + " VALUES (?, ?, ?, ?, ?, 'OPEN', ?)", guildId, channelId, messageId, authorId, text, System.currentTimeMillis() / 1000);
            id[0] = db.queryOne("SELECT last_insert_rowid()", r -> r.getLong(1));
        });
        return id[0];
    }

    public Suggestion find(String guildId, long id) {
        return db.queryOne("SELECT id, guild_id, channel_id, message_id, author_id, text, status, decided_by, reason, created_at"
                + " FROM dc_suggestions WHERE guild_id = ? AND id = ?", SuggestionStore::map, guildId, id);
    }

    public List<Suggestion> withStatus(String guildId, Status status, int limit) {
        return db.query("SELECT id, guild_id, channel_id, message_id, author_id, text, status, decided_by, reason, created_at"
                + " FROM dc_suggestions WHERE guild_id = ? AND status = ? ORDER BY id DESC LIMIT ?", SuggestionStore::map,
                guildId, status.name(), limit);
    }

    public void decide(long id, Status status, String staffId, String reason) {
        db.update("UPDATE dc_suggestions SET status = ?, decided_by = ?, reason = ? WHERE id = ?", status.name(), staffId, reason, id);
    }

    private static Suggestion map(ResultSet r) throws SQLException {
        return new Suggestion(r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getString(6),
                Status.parse(r.getString(7)), r.getString(8), r.getString(9), r.getLong(10));
    }
}
