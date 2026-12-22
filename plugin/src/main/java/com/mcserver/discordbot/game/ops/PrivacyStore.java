package com.mcserver.discordbot.game.ops;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.ops.PersonalData.Person;

import java.util.List;
import java.util.UUID;

/** Requests of people about their own data. Blocking. */
public final class PrivacyStore {

    /** @param uuid empty for someone who is only on Discord @param status OPEN, APPROVED, DONE, DENIED or WITHDRAWN */
    public record Request(long id, String kind, String uuid, String name, String discordId, String status, String note, String decidedBy, long at) { }

    private static final String COLUMNS = "SELECT id, kind, uuid, name, discord_id, status, note, decided_by, created_at FROM mc_data_requests";

    private final Database db;

    PrivacyStore(Database db) {
        this.db = db;
    }

    long add(String kind, Person p, String status, String note, long now) {
        long[] id = new long[1];
        db.transaction(() -> {
            db.update("INSERT INTO mc_data_requests(kind, uuid, name, discord_id, status, note, created_at) VALUES (?,?,?,?,?,?,?)", kind, p.id(), p.name(), p.discordId(), status, note, now);
            id[0] = db.queryOne("SELECT last_insert_rowid()", r -> r.getLong(1));
        });
        return id[0];
    }

    Request get(long id) {
        return db.queryOne(COLUMNS + " WHERE id = ?", PrivacyStore::map, id);
    }

    /** What staff still have to do something about, oldest first. */
    List<Request> waiting() {
        return db.query(COLUMNS + " WHERE status IN ('OPEN', 'APPROVED') ORDER BY id LIMIT 30", PrivacyStore::map);
    }

    List<Request> approvedDeletions() {
        return db.query(COLUMNS + " WHERE status = 'APPROVED' AND kind = 'DELETE' ORDER BY id", PrivacyStore::map);
    }

    /** The latest request of this kind that someone made, or null. */
    Request latest(String kind, Person p) {
        return db.queryOne(COLUMNS + " WHERE kind = ? AND ((uuid <> '' AND uuid = ?) OR (discord_id <> '' AND discord_id = ?)) ORDER BY id DESC", PrivacyStore::map, kind, p.id(), p.discordId());
    }

    /** Moves a request on; false when it was not in one of the {@code from} states any more. */
    boolean move(long id, String from, String to, String by, String note, long now) {
        return db.update("UPDATE mc_data_requests SET status = ?, decided_by = ?, note = ?, decided_at = ? WHERE id = ? AND instr(?, status) > 0", to, by, note, now, id, from) > 0;
    }

    void reopen(long id, String note) {
        db.update("UPDATE mc_data_requests SET status = 'OPEN', note = ? WHERE id = ?", note, id);
    }

    /** Done: the request itself no longer says who it was. */
    void finished(long id, long now) {
        db.transaction(() -> {
            Request r = get(id);
            db.update("UPDATE mc_data_requests SET status = 'DONE', decided_at = ?, note = '' WHERE id = ?", now, id);
            if (r != null) forget(person(r));
        });
    }

    void forget(Person p) {
        db.update("UPDATE mc_data_requests SET uuid = '', name = ?, discord_id = '' WHERE (uuid <> '' AND uuid = ?) OR (discord_id <> '' AND discord_id = ?)", PersonalData.GHOST_NAME, p.id(), p.discordId());
    }

    /** Who a request is about, with the Discord account they are linked to by now. */
    Person person(Request r) {
        UUID uuid = r.uuid().isEmpty() ? null : UUID.fromString(r.uuid());
        return new Person(uuid, r.name(), uuid == null || !r.discordId().isEmpty() ? r.discordId() : discordOf(uuid));
    }

    String discordOf(UUID uuid) {
        String id = db.queryOne("SELECT discord_id FROM links WHERE uuid = ?", r -> r.getString(1), uuid.toString());
        return id == null ? "" : id;
    }

    private static Request map(java.sql.ResultSet r) throws java.sql.SQLException {
        return new Request(r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getString(6), r.getString(7), r.getString(8), r.getLong(9));
    }
}
