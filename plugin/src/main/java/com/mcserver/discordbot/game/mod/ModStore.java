package com.mcserver.discordbot.game.mod;

import com.mcserver.discordbot.db.Database;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Stored punishments (table {@code mc_punishments}). Rows are never deleted, only revoked. Blocking calls: use them
 * from the database thread or an async task, never from the main thread or an event that must answer at once.
 */
public class ModStore {

    private static final String COLUMNS = "id, target_uuid, target_name, actor_uuid, actor_name, kind, reason,"
            + " created_at, expires_at, revoked_at, revoked_by";

    private final Database db;

    private volatile java.util.function.Consumer<Punishment> listener = p -> { };

    public ModStore(Database db) {
        this.db = db;
    }

    /** Told about each new mute and warning, on the thread that stored it. */
    public void onAdd(java.util.function.Consumer<Punishment> to) {
        this.listener = to;
    }

    /** Stores a new punishment (its {@code id} is ignored) and returns it with the id the database gave it. */
    public Punishment add(Punishment p) {
        long[] id = new long[1];
        db.transaction(() -> {
            db.update("INSERT INTO mc_punishments(target_uuid, target_name, actor_uuid, actor_name, kind, reason,"
                            + " created_at, expires_at, revoked_at, revoked_by) VALUES (?,?,?,?,?,?,?,?,?,?)",
                    p.target().toString(), p.targetName(), p.actor() == null ? null : p.actor().toString(), p.actorName(),
                    p.kind().name(), p.reason(), p.createdAt(), p.expiresAt(), p.revokedAt(), p.revokedBy());
            Long rowId = db.queryOne("SELECT last_insert_rowid()", r -> r.getLong(1));
            id[0] = rowId == null ? 0 : rowId;
        });
        Punishment stored = new Punishment(id[0], p.target(), p.targetName(), p.actor(), p.actorName(), p.kind(), p.reason(),
                p.createdAt(), p.expiresAt(), p.revokedAt(), p.revokedBy());
        listener.accept(stored);
        return stored;
    }

    public Punishment get(long id) {
        return db.queryOne("SELECT " + COLUMNS + " FROM mc_punishments WHERE id = ?", ModStore::map, id);
    }

    /** Everything on record for a player, oldest first, revoked and ended rows included. */
    public List<Punishment> history(UUID target) {
        return db.query("SELECT " + COLUMNS + " FROM mc_punishments WHERE target_uuid = ? ORDER BY id",
                ModStore::map, target.toString());
    }

    /** Mutes that are not revoked and have not ended at {@code nowSeconds}, oldest first. */
    public List<Punishment> liveMutes(UUID target, long nowSeconds) {
        return db.query("SELECT " + COLUMNS + " FROM mc_punishments WHERE target_uuid = ? AND kind = 'MUTE'"
                + " AND revoked_at IS NULL AND (expires_at IS NULL OR expires_at > ?) ORDER BY id",
                ModStore::map, target.toString(), nowSeconds);
    }

    /** Warnings that have not been revoked (a warning never expires). */
    public int activeWarnings(UUID target) {
        Integer n = db.queryOne("SELECT COUNT(*) FROM mc_punishments WHERE target_uuid = ? AND kind = 'WARN'"
                + " AND revoked_at IS NULL", r -> r.getInt(1), target.toString());
        return n == null ? 0 : n;
    }

    /**
     * Lifts one punishment. False when the id does not exist or was already lifted (the first revoke is kept, as in
     * {@link Punishment#revoke}).
     */
    public boolean revoke(long id, long nowSeconds, String by) {
        return db.update("UPDATE mc_punishments SET revoked_at = ?, revoked_by = ? WHERE id = ? AND revoked_at IS NULL",
                nowSeconds, by, id) > 0;
    }

    /** Lifts every mute that is still in force for the player, in one transaction. Returns what was lifted. */
    public List<Punishment> revokeLiveMutes(UUID target, long nowSeconds, String by) {
        List<Punishment> lifted = new ArrayList<>();
        db.transaction(() -> {
            for (Punishment mute : liveMutes(target, nowSeconds)) {
                if (revoke(mute.id(), nowSeconds, by)) lifted.add(mute.revoke(nowSeconds, by));
            }
        });
        return lifted;
    }

    private static Punishment map(ResultSet r) throws SQLException {
        String actor = r.getString(4);
        long expires = r.getLong(9);
        boolean noExpiry = r.wasNull();
        long revoked = r.getLong(10);
        boolean notRevoked = r.wasNull();
        return new Punishment(r.getLong(1), UUID.fromString(r.getString(2)), r.getString(3),
                actor == null ? null : UUID.fromString(actor), r.getString(5), PunishKind.valueOf(r.getString(6)),
                r.getString(7), r.getLong(8), noExpiry ? null : expires, notRevoked ? null : revoked, r.getString(11));
    }
}
