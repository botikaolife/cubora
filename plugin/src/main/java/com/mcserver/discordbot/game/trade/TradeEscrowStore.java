package com.mcserver.discordbot.game.trade;

import com.mcserver.discordbot.db.Database;

import java.util.Map;

/**
 * Table {@code trade_escrow}: one row per player holding the serialised items that player is owed. While a trade is
 * open the row holds the player's own offer (to give back after a crash); at completion the rows are replaced, in the
 * same transaction as the money, by what each player is about to receive. A row is deleted only after the items have
 * been handed over and the player's data saved. Data is an opaque string here ({@code Inventories.encode}).
 */
final class TradeEscrowStore {

    private final Database db;

    TradeEscrowStore(Database db) {
        this.db = db;
    }

    void put(String uuid, String data, long now) {
        db.update("INSERT INTO trade_escrow(uuid, items, created_at) VALUES (?,?,?)"
                + " ON CONFLICT(uuid) DO UPDATE SET items = excluded.items, created_at = excluded.created_at", uuid, data, now);
    }

    void delete(String uuid) {
        db.update("DELETE FROM trade_escrow WHERE uuid = ?", uuid);
    }

    String get(String uuid) {
        return db.queryOne("SELECT items FROM trade_escrow WHERE uuid = ?", row -> row.getString(1), uuid);
    }

    /** Sets each row, or deletes it when the value is {@code null}. Join the caller's open transaction; does not open one. */
    void replaceInTransaction(long now, Map<String, String> rows) {
        for (Map.Entry<String, String> row : rows.entrySet()) {
            if (row.getValue() == null) delete(row.getKey());
            else put(row.getKey(), row.getValue(), now);
        }
    }
}
