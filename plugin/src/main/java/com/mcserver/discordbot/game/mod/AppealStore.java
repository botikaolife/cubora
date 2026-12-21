package com.mcserver.discordbot.game.mod;

import com.mcserver.discordbot.db.Database;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Appeals against a mute, warning, ban or kick. Blocking: database thread only. */
public class AppealStore {

    public record Appeal(long id, UUID player, String playerName, String caseRef, String body, String status, long createdAt,
                         String decidedBy, String note) { }

    /** A parsed case reference: {@code B12} is ban/kick 12, {@code P12} or {@code 12} is mute/warning 12. */
    public record CaseRef(boolean sanction, long id) {
        public String text() {
            return (sanction ? "B" : "P") + id;
        }
    }

    private final Database db;

    public AppealStore(Database db) {
        this.db = db;
    }

    /** Pure: reads {@code B12}, {@code P12} or {@code 12}; null for anything else. */
    public static CaseRef parse(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String s = raw.strip().toUpperCase(Locale.ROOT);
        boolean sanction = s.startsWith("B");
        if (sanction || s.startsWith("P")) s = s.substring(1);
        if (!s.matches("\\d{1,12}")) return null;
        long id = Long.parseLong(s);
        return id <= 0 ? null : new CaseRef(sanction, id);
    }

    /** True when the player already has an open appeal for this case. */
    public boolean hasOpen(UUID player, String caseRef) {
        Integer n = db.queryOne("SELECT COUNT(*) FROM mc_appeals WHERE player_uuid = ? AND case_ref = ? AND status = 'OPEN'",
                r -> r.getInt(1), player.toString(), caseRef);
        return n != null && n > 0;
    }

    public void add(UUID player, String name, String caseRef, String body, long now) {
        db.update("INSERT INTO mc_appeals(player_uuid, player_name, case_ref, body, status, created_at) VALUES (?,?,?,?, 'OPEN', ?)",
                player.toString(), name, caseRef, body, now);
    }

    public List<Appeal> open() {
        return db.query("SELECT id, player_uuid, player_name, case_ref, body, status, created_at, decided_by, note FROM mc_appeals"
                + " WHERE status = 'OPEN' ORDER BY id LIMIT 30", AppealStore::map);
    }

    public Appeal get(long id) {
        return db.queryOne("SELECT id, player_uuid, player_name, case_ref, body, status, created_at, decided_by, note FROM mc_appeals"
                + " WHERE id = ?", AppealStore::map, id);
    }

    /** Closes an open appeal; false when it is not open. */
    public boolean decide(long id, boolean accepted, String by, String note, long now) {
        return db.update("UPDATE mc_appeals SET status = ?, decided_by = ?, decided_at = ?, note = ? WHERE id = ? AND status = 'OPEN'",
                accepted ? "ACCEPTED" : "DENIED", by, now, note, id) > 0;
    }

    private static Appeal map(java.sql.ResultSet r) throws java.sql.SQLException {
        return new Appeal(r.getLong(1), UUID.fromString(r.getString(2)), r.getString(3), r.getString(4), r.getString(5),
                r.getString(6), r.getLong(7), r.getString(8), r.getString(9));
    }
}
