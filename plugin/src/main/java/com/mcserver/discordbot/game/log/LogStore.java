package com.mcserver.discordbot.game.log;

import com.mcserver.discordbot.db.Database;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

/**
 * Stored activity rows (table {@code mc_activity}). Rows are never edited, only removed by {@link #prune}. Blocking
 * calls: use them from the database thread or an async task, never from the main thread.
 */
public class LogStore {

    private static final String COLUMNS = "id, player_uuid, player_name, kind, detail, world, x, y, z, created_at";

    private final Database db;

    public LogStore(Database db) {
        this.db = db;
    }

    /** Stores a row (its {@code id} is ignored) and returns it with the id the database gave it. */
    public LogEntry add(LogEntry e) {
        long[] id = new long[1];
        db.transaction(() -> {
            db.update("INSERT INTO mc_activity(player_uuid, player_name, kind, detail, world, x, y, z, created_at)"
                            + " VALUES (?,?,?,?,?,?,?,?,?)",
                    e.player().toString(), e.playerName(), e.kind().name(), e.detail(), e.world(),
                    e.hasPlace() ? e.x() : null, e.hasPlace() ? e.y() : null, e.hasPlace() ? e.z() : null, e.createdAt());
            Long rowId = db.queryOne("SELECT last_insert_rowid()", r -> r.getLong(1));
            id[0] = rowId == null ? 0 : rowId;
        });
        return new LogEntry(id[0], e.kind(), e.player(), e.playerName(), e.detail(), e.world(),
                e.hasPlace() ? e.x() : 0, e.hasPlace() ? e.y() : 0, e.hasPlace() ? e.z() : 0, e.createdAt());
    }

    /** The newest {@code limit} rows of a player, newest first (same order as {@link LogView#history}). */
    public List<LogEntry> history(UUID player, int limit) {
        if (limit <= 0) return List.of();
        return db.query("SELECT " + COLUMNS + " FROM mc_activity WHERE player_uuid = ?"
                + " ORDER BY created_at DESC, id DESC LIMIT ?", LogStore::map, player.toString(), limit);
    }

    /** All rows a player has. */
    public long count(UUID player) {
        Long n = db.queryOne("SELECT COUNT(*) FROM mc_activity WHERE player_uuid = ?", r -> r.getLong(1), player.toString());
        return n == null ? 0 : n;
    }

    /** Rows of every player. */
    public long countAll() {
        Long n = db.queryOne("SELECT COUNT(*) FROM mc_activity", r -> r.getLong(1));
        return n == null ? 0 : n;
    }

    /** Removes the rows created before {@code cutoffSeconds} (a row made exactly then stays). Returns how many. */
    public int prune(long cutoffSeconds) {
        return db.update("DELETE FROM mc_activity WHERE created_at < ?", cutoffSeconds);
    }

    private static LogEntry map(ResultSet r) throws SQLException {
        String world = r.getString(6);
        // x, y, z are NULL exactly when there is no world (table CHECK); getInt then reads 0, as LogEntry expects.
        return new LogEntry(r.getLong(1), LogKind.valueOf(r.getString(4)), UUID.fromString(r.getString(2)),
                r.getString(3), r.getString(5), world, r.getInt(7), r.getInt(8), r.getInt(9), r.getLong(10));
    }
}
