package com.mcserver.discordbot.game.progress;

import com.mcserver.discordbot.db.Database;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The shared delivery box: items owed to a player (auction purchases, expired listings, crate and season rewards).
 * A row is either {@code plain:MATERIAL:count} or an encoded item stack. {@link #take} deletes what it returns in one
 * transaction, so an item can be handed out only once. Blocking: database thread only.
 */
public class DeliveryStore {

    public record Row(long id, String item, String source) { }

    private final Database db;

    public DeliveryStore(Database db) {
        this.db = db;
    }

    public static String plain(String material, long count) {
        return "plain:" + material + ":" + count;
    }

    /** Plain statement: safe inside a caller's transaction. */
    public void add(UUID uuid, String item, String source, long now) {
        db.update("INSERT INTO mc_deliveries(uuid, item, source, created_at) VALUES (?,?,?,?)", uuid.toString(), item, source, now);
    }

    public int count(UUID uuid) {
        Integer n = db.queryOne("SELECT COUNT(*) FROM mc_deliveries WHERE uuid = ?", r -> r.getInt(1), uuid.toString());
        return n == null ? 0 : n;
    }

    /** Removes and returns up to {@code limit} of the oldest rows. */
    public List<Row> take(UUID uuid, int limit) {
        List<Row> out = new ArrayList<>();
        db.transaction(() -> {
            out.addAll(db.query("SELECT id, item, source FROM mc_deliveries WHERE uuid = ? ORDER BY id LIMIT ?",
                    r -> new Row(r.getLong(1), r.getString(2), r.getString(3)), uuid.toString(), Math.max(1, limit)));
            for (Row row : out) db.update("DELETE FROM mc_deliveries WHERE id = ?", row.id());
        });
        return out;
    }

    /** Puts taken rows back (the player left before they could be handed over). */
    public void restore(UUID uuid, List<Row> rows, long now) {
        db.transaction(() -> {
            for (Row row : rows) add(uuid, row.item(), row.source(), now);
        });
    }
}
