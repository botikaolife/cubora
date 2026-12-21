package com.mcserver.discordbot.game.stats;

import com.mcserver.discordbot.db.Database;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

/** Persistent player statistics. Blocking calls - use from the database thread. */
public class StatsStore {

    public record PlayerStats(UUID uuid, String name, long firstJoin, long lastSeen, long joins, long playtimeSeconds,
                              long deaths, long kills, long mobKills, long blocksBroken, long blocksPlaced) {
        public double kdRatio() {
            return deaths == 0 ? kills : Math.round(kills * 100.0 / deaths) / 100.0;
        }
    }

    /** Amounts to add to a player's totals. */
    public static final class Delta {
        public long playSeconds;
        public int deaths;
        public int kills;
        public int mobKills;
        public int broken;
        public int placed;

        public boolean isEmpty() {
            return playSeconds == 0 && deaths == 0 && kills == 0 && mobKills == 0 && broken == 0 && placed == 0;
        }
    }

    private static final String SELECT = "SELECT s.uuid, COALESCE(p.name, s.uuid), s.first_join, s.last_seen, s.joins,"
            + " s.playtime_seconds, s.deaths, s.kills, s.mob_kills, s.blocks_broken, s.blocks_placed"
            + " FROM player_stats s LEFT JOIN players p ON p.uuid = s.uuid";

    private final Database db;

    public StatsStore(Database db) {
        this.db = db;
    }

    private static PlayerStats map(ResultSet r) throws SQLException {
        return new PlayerStats(UUID.fromString(r.getString(1)), r.getString(2), r.getLong(3), r.getLong(4), r.getLong(5),
                r.getLong(6), r.getLong(7), r.getLong(8), r.getLong(9), r.getLong(10), r.getLong(11));
    }

    /** Records a login: creates the row on the first join, otherwise bumps the join count. */
    public void recordJoin(UUID uuid, long now) {
        db.update("INSERT INTO player_stats(uuid, first_join, last_seen, joins) VALUES (?,?,?,1)"
                + " ON CONFLICT(uuid) DO UPDATE SET last_seen = excluded.last_seen, joins = joins + 1", uuid.toString(), now, now);
    }

    public void add(UUID uuid, Delta d, long now) {
        // A player can have counters before a row exists only if the join record failed; create it so nothing is lost.
        db.update("INSERT INTO player_stats(uuid, first_join, last_seen) VALUES (?,?,?) ON CONFLICT(uuid) DO NOTHING",
                uuid.toString(), now, now);
        db.update("UPDATE player_stats SET last_seen = ?, playtime_seconds = playtime_seconds + ?, deaths = deaths + ?,"
                        + " kills = kills + ?, mob_kills = mob_kills + ?, blocks_broken = blocks_broken + ?,"
                        + " blocks_placed = blocks_placed + ? WHERE uuid = ?",
                now, d.playSeconds, d.deaths, d.kills, d.mobKills, d.broken, d.placed, uuid.toString());
    }

    public PlayerStats find(UUID uuid) {
        return db.queryOne(SELECT + " WHERE s.uuid = ?", StatsStore::map, uuid.toString());
    }

    public List<PlayerStats> topPlaytime(int limit) {
        return db.query(SELECT + " ORDER BY s.playtime_seconds DESC LIMIT ?", StatsStore::map, limit);
    }
}
