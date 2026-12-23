package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.db.Database;

import java.util.UUID;

/** Payments made from Discord ({@code dc_payments}), kept for the daily limit and for disputes. Blocking. */
public final class PaymentStore {

    private final Database db;

    public PaymentStore(Database db) {
        this.db = db;
    }

    public void add(String discordId, UUID from, UUID to, long cents, long now) {
        db.update("INSERT INTO dc_payments(discord_id, from_uuid, to_uuid, cents, created_at) VALUES (?, ?, ?, ?, ?)",
                discordId, from.toString(), to.toString(), cents, now);
    }

    /** What this player paid from Discord since {@code since}. */
    public long paidSince(UUID from, long since) {
        Long sum = db.queryOne("SELECT COALESCE(SUM(cents), 0) FROM dc_payments WHERE from_uuid = ? AND created_at > ?", r -> r.getLong(1), from.toString(), since);
        return sum == null ? 0 : sum;
    }
}
