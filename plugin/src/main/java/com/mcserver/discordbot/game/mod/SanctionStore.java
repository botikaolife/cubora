package com.mcserver.discordbot.game.mod;

import com.mcserver.discordbot.db.Database;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

/** Bans and kicks in SQLite. Every method blocks: call it on the database thread (or async pre-login). */
public class SanctionStore {

    private static final String COLUMNS = "id, target_uuid, target_name, actor_name, kind, reason, created_at, expires_at, revoked_at, revoked_by";

    /** Told about each new ban and kick, on the thread that stored it. */
    @FunctionalInterface
    public interface Listener {
        void added(UUID target, String targetName, String actorName, String kind, String reason, Long expiresAt);
    }

    private final Database db;
    private volatile Listener listener = (target, name, actor, kind, reason, expires) -> { };

    public SanctionStore(Database db) {
        this.db = db;
    }

    public void onAdd(Listener to) {
        this.listener = to;
    }

    public long add(UUID target, String targetName, UUID actor, String actorName, String kind, String reason, long now, Long expiresAt) {
        final long[] id = new long[1];
        db.transaction(() -> {
            db.update("INSERT INTO mc_sanctions(target_uuid, target_name, actor_uuid, actor_name, kind, reason, created_at, expires_at)"
                    + " VALUES (?,?,?,?,?,?,?,?)", target.toString(), targetName, actor == null ? null : actor.toString(), actorName,
                    kind, reason, now, expiresAt);
            Long last = db.queryOne("SELECT last_insert_rowid()", r -> r.getLong(1));
            id[0] = last == null ? 0 : last;
        });
        listener.added(target, targetName, actorName, kind, reason, expiresAt);
        return id[0];
    }

    public Sanction get(long id) {
        return db.queryOne("SELECT " + COLUMNS + " FROM mc_sanctions WHERE id = ?", SanctionStore::map, id);
    }

    /** The newest ban in force for this player, or null. */
    public Sanction activeBan(UUID target, long now) {
        return db.queryOne("SELECT " + COLUMNS + " FROM mc_sanctions WHERE target_uuid = ? AND kind = 'BAN' AND revoked_at IS NULL"
                + " AND (expires_at IS NULL OR expires_at > ?) ORDER BY id DESC LIMIT 1", SanctionStore::map, target.toString(), now);
    }

    /** Lifts every ban in force for this player. Returns how many were lifted. */
    public int unban(UUID target, long now, String by) {
        return db.update("UPDATE mc_sanctions SET revoked_at = ?, revoked_by = ? WHERE target_uuid = ? AND kind = 'BAN'"
                + " AND revoked_at IS NULL AND (expires_at IS NULL OR expires_at > ?)", now, by, target.toString(), now);
    }

    /** Lifts one ban by its number; false when it is not a ban in force. */
    public boolean revoke(long id, long now, String by) {
        return db.update("UPDATE mc_sanctions SET revoked_at = ?, revoked_by = ? WHERE id = ? AND kind = 'BAN' AND revoked_at IS NULL",
                now, by, id) > 0;
    }

    public List<Sanction> history(UUID target) {
        return db.query("SELECT " + COLUMNS + " FROM mc_sanctions WHERE target_uuid = ? ORDER BY id DESC LIMIT 20",
                SanctionStore::map, target.toString());
    }

    private static Sanction map(ResultSet r) throws SQLException {
        return new Sanction(r.getLong(1), UUID.fromString(r.getString(2)), r.getString(3), r.getString(4), r.getString(5),
                r.getString(6), r.getLong(7), (Long) nullable(r, 8), (Long) nullable(r, 9), r.getString(10));
    }

    private static Object nullable(ResultSet r, int col) throws SQLException {
        long v = r.getLong(col);
        return r.wasNull() ? null : v;
    }
}
