package com.mcserver.discordbot.guild.apps;

import com.mcserver.discordbot.db.Database;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Applications ({@code dc_applications}) and the pure rules for form names and decisions. */
public class ApplicationStore {

    public enum Status { PENDING, INTERVIEW, ACCEPTED, DENIED }

    public record Application(long id, String guildId, String userId, String form, String answers, Status status,
                              String reviewerId, String reason, long createdAt) {
        public boolean decided() { return status == Status.ACCEPTED || status == Status.DENIED; }
    }

    private static final Pattern NAME = Pattern.compile("[a-z0-9-]{1,20}");

    private final Database db;

    public ApplicationStore(Database db) {
        this.db = db;
    }

    /** A form name in lower case, or null when it isn't 1-20 letters, digits or dashes. */
    public static String formName(String raw) {
        if (raw == null) return null;
        String name = raw.trim().toLowerCase(Locale.ROOT);
        return NAME.matcher(name).matches() ? name : null;
    }

    /** Whether a decision may move an application from {@code from} to {@code to}. Decided applications stay decided. */
    public static boolean canMove(Status from, Status to) {
        if (from == Status.ACCEPTED || from == Status.DENIED) return false;
        return to != Status.PENDING && from != to;
    }

    public long create(String guildId, String userId, String form, String answers) {
        long[] id = new long[1];
        db.transaction(() -> {
            db.update("INSERT INTO dc_applications(guild_id, user_id, form, answers, status, created_at) VALUES (?, ?, ?, ?, 'PENDING', ?)",
                    guildId, userId, form, answers, System.currentTimeMillis() / 1000);
            id[0] = db.queryOne("SELECT last_insert_rowid()", r -> r.getLong(1));
        });
        return id[0];
    }

    public Application find(String guildId, long id) {
        return db.queryOne("SELECT id, guild_id, user_id, form, answers, status, reviewer_id, reason, created_at FROM dc_applications"
                + " WHERE guild_id = ? AND id = ?", ApplicationStore::map, guildId, id);
    }

    /** True when the member already has an undecided application for this form. */
    public boolean hasOpen(String guildId, String userId, String form) {
        return db.queryOne("SELECT 1 FROM dc_applications WHERE guild_id = ? AND user_id = ? AND form = ? AND status IN ('PENDING','INTERVIEW')",
                r -> r.getInt(1), guildId, userId, form) != null;
    }

    public List<Application> withStatus(String guildId, Status status, int limit) {
        return db.query("SELECT id, guild_id, user_id, form, answers, status, reviewer_id, reason, created_at FROM dc_applications"
                + " WHERE guild_id = ? AND status = ? ORDER BY id DESC LIMIT ?", ApplicationStore::map, guildId, status.name(), limit);
    }

    /** Applies a decision if the application is still in {@code expected}; false when someone else decided first. */
    public boolean decide(long id, Status expected, Status to, String reviewerId, String reason) {
        return db.update("UPDATE dc_applications SET status = ?, reviewer_id = ?, reason = ?, decided_at = ? WHERE id = ? AND status = ?",
                to.name(), reviewerId, reason, System.currentTimeMillis() / 1000, id, expected.name()) > 0;
    }

    private static Application map(ResultSet r) throws SQLException {
        return new Application(r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5),
                Status.valueOf(r.getString(6)), r.getString(7), r.getString(8), r.getLong(9));
    }
}
