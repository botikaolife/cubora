package com.mcserver.discordbot.game.blocklog;

import com.mcserver.discordbot.db.Database;

import java.util.List;
import java.util.UUID;

/** Block history in SQLite. Blocking: database thread only. */
public class BlockLogStore {

    public record Entry(long id, String world, int x, int y, int z, UUID player, String playerName, String action,
                        String blockData, long createdAt, boolean rolledBack) { }

    private static final String COLUMNS = "id, world, x, y, z, player_uuid, player_name, action, block_data, created_at, rolled_back";

    private final Database db;

    public BlockLogStore(Database db) {
        this.db = db;
    }

    /** Writes a batch in one transaction. */
    public void addAll(List<Entry> entries) {
        if (entries.isEmpty()) return;
        db.transaction(() -> {
            for (Entry e : entries) {
                db.update("INSERT INTO mc_blocklog(world, x, y, z, player_uuid, player_name, action, block_data, created_at)"
                        + " VALUES (?,?,?,?,?,?,?,?,?)", e.world(), e.x(), e.y(), e.z(),
                        e.player() == null ? null : e.player().toString(), e.playerName(), e.action(), e.blockData(), e.createdAt());
            }
        });
    }

    /** Newest first, at one block. */
    public List<Entry> at(String world, int x, int y, int z, int limit) {
        return db.query("SELECT " + COLUMNS + " FROM mc_blocklog WHERE world = ? AND x = ? AND y = ? AND z = ? ORDER BY id DESC LIMIT ?",
                BlockLogStore::map, world, x, y, z, limit);
    }

    /** Changes by one player since {@code since}, newest first, not yet rolled back (BREAK and PLACE only). */
    public List<Entry> byPlayer(UUID player, long since, int limit) {
        return db.query("SELECT " + COLUMNS + " FROM mc_blocklog WHERE player_uuid = ? AND created_at >= ? AND rolled_back = 0"
                + " AND action IN ('BREAK','PLACE') ORDER BY id DESC LIMIT ?", BlockLogStore::map, player.toString(), since, limit);
    }

    public void markRolledBack(List<Long> ids) {
        if (ids.isEmpty()) return;
        db.transaction(() -> {
            for (long id : ids) db.update("UPDATE mc_blocklog SET rolled_back = 1 WHERE id = ?", id);
        });
    }

    public int prune(long cutoff) {
        return db.update("DELETE FROM mc_blocklog WHERE created_at < ?", cutoff);
    }

    private static Entry map(java.sql.ResultSet r) throws java.sql.SQLException {
        String uuid = r.getString(6);
        return new Entry(r.getLong(1), r.getString(2), r.getInt(3), r.getInt(4), r.getInt(5), uuid == null ? null : UUID.fromString(uuid),
                r.getString(7), r.getString(8), r.getString(9), r.getLong(10), r.getInt(11) != 0);
    }
}
