package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.db.Database;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

/** Votes on server settings ({@code dc_setting_votes}) and who voted what. Blocking. */
public final class SettingVoteStore {

    /** WAITING: the members said yes, and staff have not confirmed it yet. */
    public enum Status { OPEN, WAITING, DONE }

    /** @param world a game world's id, or empty for the whole server @param on what a yes means @param auto a yes counts without staff */
    public record Vote(long id, String guildId, String channelId, String messageId, String topic, String world, boolean on, boolean auto, long endsAt, Status status, String startedBy) { }

    public record Count(int yes, int no) {
        /** A tie changes nothing. */
        public boolean passed(long fewest) {
            return yes > no && yes + no >= fewest;
        }
    }

    private static final String COLUMNS = "SELECT id, guild_id, channel_id, message_id, topic, world, wanted, auto, ends_at, status, started_by FROM dc_setting_votes ";

    private final Database db;

    public SettingVoteStore(Database db) {
        this.db = db;
    }

    /** The id of the new vote, or -1 when there is an open one about the same thing. */
    public long create(Vote v) {
        long[] id = {-1};
        db.transaction(() -> {
            Integer same = db.queryOne("SELECT COUNT(*) FROM dc_setting_votes WHERE topic = ? AND world = ? AND status <> 'DONE'", r -> r.getInt(1), v.topic(), v.world());
            if (same != null && same > 0) return;
            db.update("INSERT INTO dc_setting_votes(guild_id, channel_id, message_id, topic, world, wanted, auto, ends_at, status, started_by) VALUES (?,?,?,?,?,?,?,?,?,?)",
                    v.guildId(), v.channelId(), v.messageId(), v.topic(), v.world(), v.on() ? 1 : 0, v.auto() ? 1 : 0, v.endsAt(), v.status().name(), v.startedBy());
            id[0] = db.queryOne("SELECT last_insert_rowid()", r -> r.getLong(1));
        });
        return id[0];
    }

    public void message(long id, String messageId) {
        db.update("UPDATE dc_setting_votes SET message_id = ? WHERE id = ?", messageId, id);
    }

    public Vote find(String guildId, long id) {
        return db.queryOne(COLUMNS + "WHERE guild_id = ? AND id = ?", SettingVoteStore::map, guildId, id);
    }

    /** Those that are not over, or wait for staff. */
    public List<Vote> open(String guildId) {
        return db.query(COLUMNS + "WHERE guild_id = ? AND status <> 'DONE' ORDER BY id", SettingVoteStore::map, guildId);
    }

    public List<Vote> due(long now) {
        return db.query(COLUMNS + "WHERE status = 'OPEN' AND ends_at <= ? ORDER BY id", SettingVoteStore::map, now);
    }

    /** False when somebody else was faster, so nothing is carried out twice. */
    public boolean move(long id, Status from, Status to) {
        return db.update("UPDATE dc_setting_votes SET status = ? WHERE id = ? AND status = ?", to.name(), id, from.name()) == 1;
    }

    /** False when the vote is over. Voting again changes the answer. */
    public boolean answer(long id, String discordId, boolean yes, long now) {
        return db.update("INSERT INTO dc_setting_vote_answers(vote_id, discord_id, yes) SELECT id, ?, ? FROM dc_setting_votes WHERE id = ? AND status = 'OPEN' AND ends_at > ?"
                + " ON CONFLICT(vote_id, discord_id) DO UPDATE SET yes = excluded.yes", discordId, yes ? 1 : 0, id, now) > 0;
    }

    public Count count(long id) {
        return db.queryOne("SELECT COALESCE(SUM(yes), 0), COUNT(*) FROM dc_setting_vote_answers WHERE vote_id = ?", r -> new Count(r.getInt(1), r.getInt(2) - r.getInt(1)), id);
    }

    private static Vote map(ResultSet r) throws SQLException {
        return new Vote(r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getString(6), r.getInt(7) == 1, r.getInt(8) == 1, r.getLong(9),
                Status.valueOf(r.getString(10)), r.getString(11));
    }
}
