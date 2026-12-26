package com.mcserver.discordbot.guild.giveaway;

import com.mcserver.discordbot.db.Database;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

/** Giveaways and their entries ({@code dc_giveaways}, {@code dc_giveaway_entries}). */
public class GiveawayStore {

    public record Giveaway(long id, String guildId, String channelId, String messageId, String hostId, String prize,
                           int winners, String requiredRoleId, boolean linkedOnly, long endsAt, String status, String winnerIds) {
        public boolean active() { return "ACTIVE".equals(status); }
    }

    private static final String COLUMNS = "id, guild_id, channel_id, message_id, host_id, prize, winners, required_role_id,"
            + " linked_only, ends_at, status, winner_ids";

    private final Database db;

    public GiveawayStore(Database db) {
        this.db = db;
    }

    public long create(String guildId, String channelId, String hostId, String prize, int winners, String roleId, boolean linkedOnly, long endsAt) {
        long[] id = new long[1];
        db.transaction(() -> {
            db.update("INSERT INTO dc_giveaways(guild_id, channel_id, host_id, prize, winners, required_role_id, linked_only, ends_at, status)"
                    + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'ACTIVE')", guildId, channelId, hostId, prize, winners, roleId, linkedOnly, endsAt);
            id[0] = db.queryOne("SELECT last_insert_rowid()", r -> r.getLong(1));
        });
        return id[0];
    }

    public void setMessage(long id, String messageId) {
        db.update("UPDATE dc_giveaways SET message_id = ? WHERE id = ?", messageId, id);
    }

    public Giveaway find(String guildId, long id) {
        return db.queryOne("SELECT " + COLUMNS + " FROM dc_giveaways WHERE guild_id = ? AND id = ?", GiveawayStore::map, guildId, id);
    }

    public List<Giveaway> active(String guildId) {
        return db.query("SELECT " + COLUMNS + " FROM dc_giveaways WHERE guild_id = ? AND status = 'ACTIVE' ORDER BY ends_at",
                GiveawayStore::map, guildId);
    }

    /** The one that ended last, for a reroll without a number; null when none has ended. */
    public Giveaway lastEnded(String guildId) {
        return db.queryOne("SELECT " + COLUMNS + " FROM dc_giveaways WHERE guild_id = ? AND status = 'ENDED' ORDER BY ends_at DESC, id DESC LIMIT 1",
                GiveawayStore::map, guildId);
    }

    public List<Giveaway> due(long now) {
        return db.query("SELECT " + COLUMNS + " FROM dc_giveaways WHERE status = 'ACTIVE' AND ends_at <= ? ORDER BY ends_at LIMIT 20",
                GiveawayStore::map, now);
    }

    /** Adds the entry, or removes it if it was there. True when the member is now entered. Only while active. */
    public boolean toggleEntry(long id, String userId) {
        boolean[] entered = new boolean[1];
        db.transaction(() -> {
            if (db.update("DELETE FROM dc_giveaway_entries WHERE giveaway_id = ? AND user_id = ?", id, userId) == 0) {
                db.update("INSERT INTO dc_giveaway_entries(giveaway_id, user_id) VALUES (?, ?)", id, userId);
                entered[0] = true;
            }
        });
        return entered[0];
    }

    public List<String> entries(long id) {
        return db.query("SELECT user_id FROM dc_giveaway_entries WHERE giveaway_id = ?", r -> r.getString(1), id);
    }

    public int entryCount(long id) {
        Integer n = db.queryOne("SELECT COUNT(*) FROM dc_giveaway_entries WHERE giveaway_id = ?", r -> r.getInt(1), id);
        return n == null ? 0 : n;
    }

    /** Ends an active giveaway once; false when it had already ended or was cancelled. */
    public boolean end(long id, String winnerIds) {
        return db.update("UPDATE dc_giveaways SET status = 'ENDED', winner_ids = ? WHERE id = ? AND status = 'ACTIVE'", winnerIds, id) > 0;
    }

    public void setWinners(long id, String winnerIds) {
        db.update("UPDATE dc_giveaways SET winner_ids = ? WHERE id = ?", winnerIds, id);
    }

    public boolean cancel(long id) {
        return db.update("UPDATE dc_giveaways SET status = 'CANCELLED' WHERE id = ? AND status = 'ACTIVE'", id) > 0;
    }

    private static Giveaway map(ResultSet r) throws SQLException {
        return new Giveaway(r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getString(6),
                r.getInt(7), r.getString(8), r.getInt(9) == 1, r.getLong(10), r.getString(11), r.getString(12));
    }
}
