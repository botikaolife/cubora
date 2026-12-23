package com.mcserver.discordbot.game.staff;

import com.mcserver.discordbot.db.Database;

import java.util.List;
import java.util.UUID;

/** Whitelist requests made by players who tried to join while not whitelisted. Blocking: database thread only. */
public class WhitelistStore {

    public record Request(UUID uuid, String name, long requestedAt, String status) { }

    private final Database db;

    public WhitelistStore(Database db) {
        this.db = db;
    }

    /** Records a request; a request that was already decided keeps its decision. True when it is new or still pending. */
    public boolean request(UUID uuid, String name, long now) {
        db.update("INSERT INTO mc_whitelist_requests(uuid, name, requested_at, status) VALUES (?,?,?,'PENDING')"
                + " ON CONFLICT(uuid) DO UPDATE SET name = excluded.name WHERE status = 'PENDING'", uuid.toString(), name, now);
        String status = db.queryOne("SELECT status FROM mc_whitelist_requests WHERE uuid = ?", r -> r.getString(1), uuid.toString());
        return "PENDING".equals(status);
    }

    public List<Request> pending() {
        return db.query("SELECT uuid, name, requested_at, status FROM mc_whitelist_requests WHERE status = 'PENDING' ORDER BY requested_at LIMIT 50",
                r -> new Request(UUID.fromString(r.getString(1)), r.getString(2), r.getLong(3), r.getString(4)));
    }

    /** Marks this player's pending request decided. Returns it, or null when there is none (or somebody was faster). */
    public Request decide(UUID uuid, boolean approve, String by, long now) {
        Request req = db.queryOne("SELECT uuid, name, requested_at, status FROM mc_whitelist_requests WHERE uuid = ? AND status = 'PENDING'",
                r -> new Request(UUID.fromString(r.getString(1)), r.getString(2), r.getLong(3), r.getString(4)), uuid.toString());
        if (req == null) return null;
        int changed = db.update("UPDATE mc_whitelist_requests SET status = ?, decided_by = ?, decided_at = ? WHERE uuid = ? AND status = 'PENDING'",
                approve ? "APPROVED" : "DENIED", by, now, uuid.toString());
        return changed > 0 ? req : null;
    }

    /** Marks the newest pending request with this name decided. Returns it, or null when there is none. */
    public Request decide(String name, boolean approve, String by, long now) {
        Request req = db.queryOne("SELECT uuid, name, requested_at, status FROM mc_whitelist_requests WHERE name = ? COLLATE NOCASE"
                + " AND status = 'PENDING' ORDER BY requested_at DESC LIMIT 1",
                r -> new Request(UUID.fromString(r.getString(1)), r.getString(2), r.getLong(3), r.getString(4)), name);
        if (req == null) return null;
        db.update("UPDATE mc_whitelist_requests SET status = ?, decided_by = ?, decided_at = ? WHERE uuid = ?",
                approve ? "APPROVED" : "DENIED", by, now, req.uuid().toString());
        return req;
    }
}
