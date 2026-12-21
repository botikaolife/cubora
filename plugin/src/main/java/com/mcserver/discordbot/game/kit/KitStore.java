package com.mcserver.discordbot.game.kit;

import com.mcserver.discordbot.db.Database;

import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** When each player last claimed each kit. Blocking calls - use from the database thread. */
public class KitStore {

    private final Database db;

    public KitStore(Database db) {
        this.db = db;
    }

    /** Kit id (lower case) to epoch seconds of the last claim. */
    public Map<String, Long> claims(UUID uuid) {
        Map<String, Long> out = new HashMap<>();
        db.query("SELECT kit, claimed_at FROM kit_claims WHERE uuid = ?", row -> {
            out.put(row.getString(1).toLowerCase(Locale.ROOT), row.getLong(2));
            return null;
        }, uuid.toString());
        return out;
    }

    public void recordClaim(UUID uuid, String kit, long epochSeconds) {
        db.update("INSERT INTO kit_claims(uuid, kit, claimed_at) VALUES (?,?,?)"
                + " ON CONFLICT(uuid, kit) DO UPDATE SET claimed_at = excluded.claimed_at", uuid.toString(), kit, epochSeconds);
    }

    public void recordClaimNow(UUID uuid, String kit) {
        recordClaim(uuid, kit, Instant.now().getEpochSecond());
    }

    /** Admin: forget a player's claim so they can take the kit again. */
    public boolean resetClaim(UUID uuid, String kit) {
        return db.update("DELETE FROM kit_claims WHERE uuid = ? AND kit = ? COLLATE NOCASE", uuid.toString(), kit) > 0;
    }

    /** Admin: forget every claim of a player. Returns how many kits they can take again. */
    public int resetAll(UUID uuid) {
        return db.update("DELETE FROM kit_claims WHERE uuid = ?", uuid.toString());
    }
}
