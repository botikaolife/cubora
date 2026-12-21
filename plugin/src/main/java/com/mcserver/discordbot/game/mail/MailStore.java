package com.mcserver.discordbot.game.mail;

import com.mcserver.discordbot.db.Database;

import java.util.List;
import java.util.UUID;

/** Offline mail in SQLite. Every method blocks: call it on the database thread. */
public class MailStore {

    public record Mail(long id, UUID to, String fromName, String body, long createdAt, Long readAt) { }

    private final Database db;

    public MailStore(Database db) {
        this.db = db;
    }

    public int count(UUID to) {
        Integer n = db.queryOne("SELECT COUNT(*) FROM mc_mail WHERE to_uuid = ?", r -> r.getInt(1), to.toString());
        return n == null ? 0 : n;
    }

    public int unread(UUID to) {
        Integer n = db.queryOne("SELECT COUNT(*) FROM mc_mail WHERE to_uuid = ? AND read_at IS NULL", r -> r.getInt(1), to.toString());
        return n == null ? 0 : n;
    }

    public void send(UUID to, UUID from, String fromName, String body, long now) {
        db.update("INSERT INTO mc_mail(to_uuid, from_uuid, from_name, body, created_at) VALUES (?,?,?,?,?)",
                to.toString(), from == null ? null : from.toString(), fromName, body, now);
    }

    /** The inbox, oldest first, and marks it read. */
    public List<Mail> readAll(UUID to, long now) {
        List<Mail> mail = db.query("SELECT id, to_uuid, from_name, body, created_at, read_at FROM mc_mail WHERE to_uuid = ? ORDER BY id",
                r -> new Mail(r.getLong(1), UUID.fromString(r.getString(2)), r.getString(3), r.getString(4), r.getLong(5),
                        r.getObject(6) == null ? null : r.getLong(6)), to.toString());
        db.update("UPDATE mc_mail SET read_at = ? WHERE to_uuid = ? AND read_at IS NULL", now, to.toString());
        return mail;
    }

    /** Deletes the reader's own mail that they have read. Unread mail stays. */
    public int clearRead(UUID to) {
        return db.update("DELETE FROM mc_mail WHERE to_uuid = ? AND read_at IS NOT NULL", to.toString());
    }

    /** Deletes mail older than {@code cutoff} (epoch seconds). Used by the retention setting. */
    public int prune(long cutoff) {
        return db.update("DELETE FROM mc_mail WHERE created_at < ?", cutoff);
    }
}
