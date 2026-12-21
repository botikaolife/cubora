package com.mcserver.discordbot.guild.tickets;

import com.mcserver.discordbot.db.Database;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

/** Tickets in {@code dc_tickets}. A ticket row outlives its channel; its transcript is removed by retention only. */
public class TicketStore {

    public record Ticket(long id, String guildId, String channelId, String ownerId, String topic, String answers,
                         String status, String claimedBy, String assignedTo, long openedAt, Long closedAt,
                         String closedBy, boolean hasTranscript, Integer rating) {
        public boolean open() { return "OPEN".equals(status); }
    }

    public record Stats(int open, int closed, double averageRating, int ratings) { }

    private static final String COLUMNS = "id, guild_id, channel_id, owner_id, topic, answers, status, claimed_by, assigned_to,"
            + " opened_at, closed_at, closed_by, transcript IS NOT NULL, rating";

    private final Database db;

    public TicketStore(Database db) {
        this.db = db;
    }

    public long create(String guildId, String channelId, String ownerId, String topic, String answers, long now) {
        long[] id = new long[1];
        db.transaction(() -> {
            db.update("INSERT INTO dc_tickets(guild_id, channel_id, owner_id, topic, answers, status, opened_at) VALUES (?, ?, ?, ?, ?, 'OPEN', ?)",
                    guildId, channelId, ownerId, topic, answers, now);
            id[0] = db.queryOne("SELECT last_insert_rowid()", r -> r.getLong(1));
        });
        return id[0];
    }

    public Ticket byChannel(String channelId) {
        return db.queryOne("SELECT " + COLUMNS + " FROM dc_tickets WHERE channel_id = ?", TicketStore::map, channelId);
    }

    public Ticket byId(long id) {
        return db.queryOne("SELECT " + COLUMNS + " FROM dc_tickets WHERE id = ?", TicketStore::map, id);
    }

    public Ticket byId(String guildId, long id) {
        return db.queryOne("SELECT " + COLUMNS + " FROM dc_tickets WHERE guild_id = ? AND id = ?", TicketStore::map, guildId, id);
    }

    /** Claims an open, unclaimed ticket. False if someone else got there first or it is closed. */
    public boolean claim(long id, String staffId) {
        return db.update("UPDATE dc_tickets SET claimed_by = ? WHERE id = ? AND status = 'OPEN' AND claimed_by IS NULL", staffId, id) > 0;
    }

    public void unclaim(long id) {
        db.update("UPDATE dc_tickets SET claimed_by = NULL WHERE id = ?", id);
    }

    public void assign(long id, String staffId) {
        db.update("UPDATE dc_tickets SET assigned_to = ? WHERE id = ?", staffId, id);
    }

    /** Closes an open ticket once; false when it was already closed (a second close button press). */
    public boolean close(long id, String closedBy, String transcript, long now) {
        return db.update("UPDATE dc_tickets SET status = 'CLOSED', closed_by = ?, closed_at = ?, transcript = ? WHERE id = ? AND status = 'OPEN'",
                closedBy, now, transcript, id) > 0;
    }

    public String transcript(String guildId, long id) {
        return db.queryOne("SELECT transcript FROM dc_tickets WHERE guild_id = ? AND id = ?", r -> r.getString(1), guildId, id);
    }

    /** Stores the opener's rating once. False when already rated or not their ticket. */
    public boolean rate(long id, String ownerId, int rating) {
        return db.update("UPDATE dc_tickets SET rating = ? WHERE id = ? AND owner_id = ? AND status = 'CLOSED' AND rating IS NULL",
                rating, id, ownerId) > 0;
    }

    public List<Ticket> openIn(String guildId) {
        return db.query("SELECT " + COLUMNS + " FROM dc_tickets WHERE guild_id = ? AND status = 'OPEN' ORDER BY id", TicketStore::map, guildId);
    }

    public Stats stats(String guildId) {
        return db.queryOne("SELECT SUM(status = 'OPEN'), SUM(status = 'CLOSED'), AVG(rating), COUNT(rating) FROM dc_tickets WHERE guild_id = ?",
                r -> new Stats(r.getInt(1), r.getInt(2), r.getDouble(3), r.getInt(4)), guildId);
    }

    /** The servers that still hold transcripts, for the retention task. */
    public List<String> guildsWithTranscripts() {
        return db.query("SELECT DISTINCT guild_id FROM dc_tickets WHERE transcript IS NOT NULL", r -> r.getString(1));
    }

    /** Removes transcripts of tickets closed before {@code cutoff}. The ticket row (who, when, rating) stays. */
    public int dropTranscripts(String guildId, long cutoff) {
        return db.update("UPDATE dc_tickets SET transcript = NULL WHERE guild_id = ? AND transcript IS NOT NULL AND closed_at < ?",
                guildId, cutoff);
    }

    private static Ticket map(ResultSet r) throws SQLException {
        long closed = r.getLong(11);
        Long closedAt = r.wasNull() ? null : closed;
        int rating = r.getInt(14);
        Integer ratingValue = r.wasNull() ? null : rating;
        return new Ticket(r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getString(6),
                r.getString(7), r.getString(8), r.getString(9), r.getLong(10), closedAt, r.getString(12), r.getInt(13) == 1, ratingValue);
    }
}
