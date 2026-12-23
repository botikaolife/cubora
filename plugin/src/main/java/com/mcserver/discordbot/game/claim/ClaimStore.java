package com.mcserver.discordbot.game.claim;

import com.mcserver.discordbot.db.Database;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Claims and trust in SQLite. Blocking: database thread only. */
public class ClaimStore {

    public record Claim(String world, int cx, int cz, UUID owner, String ownerName, Set<String> flags) {
        public String key() {
            return ClaimRules.key(world, cx, cz);
        }
    }

    private final Database db;

    public ClaimStore(Database db) {
        this.db = db;
    }

    public List<Claim> all() {
        return db.query("SELECT world, cx, cz, owner_uuid, owner_name, flags FROM mc_claims",
                r -> new Claim(r.getString(1), r.getInt(2), r.getInt(3), UUID.fromString(r.getString(4)), r.getString(5),
                        ClaimRules.parseFlags(r.getString(6))));
    }

    /** Owner to trusted players. */
    public Map<UUID, Set<UUID>> trust() {
        Map<UUID, Set<UUID>> out = new HashMap<>();
        db.query("SELECT owner_uuid, trusted_uuid FROM mc_claim_trust",
                r -> out.computeIfAbsent(UUID.fromString(r.getString(1)), k -> new HashSet<>()).add(UUID.fromString(r.getString(2))));
        return out;
    }

    /** Inserts a claim; false when the chunk is already claimed. */
    public boolean add(Claim c, long now) {
        return db.update("INSERT OR IGNORE INTO mc_claims(world, cx, cz, owner_uuid, owner_name, flags, created_at) VALUES (?,?,?,?,?,?,?)",
                c.world(), c.cx(), c.cz(), c.owner().toString(), c.ownerName(), ClaimRules.flagText(c.flags()), now) > 0;
    }

    public void remove(String world, int cx, int cz) {
        db.update("DELETE FROM mc_claims WHERE world = ? AND cx = ? AND cz = ?", world, cx, cz);
    }

    public void setFlags(UUID owner, Set<String> flags) {
        db.update("UPDATE mc_claims SET flags = ? WHERE owner_uuid = ?", ClaimRules.flagText(flags), owner.toString());
    }

    public void trust(UUID owner, UUID trusted, String name) {
        db.update("INSERT INTO mc_claim_trust(owner_uuid, trusted_uuid, trusted_name) VALUES (?,?,?)"
                + " ON CONFLICT(owner_uuid, trusted_uuid) DO UPDATE SET trusted_name = excluded.trusted_name",
                owner.toString(), trusted.toString(), name);
    }

    public void untrust(UUID owner, UUID trusted) {
        db.update("DELETE FROM mc_claim_trust WHERE owner_uuid = ? AND trusted_uuid = ?", owner.toString(), trusted.toString());
    }

    public List<String> trustedNames(UUID owner) {
        return new ArrayList<>(db.query("SELECT trusted_name FROM mc_claim_trust WHERE owner_uuid = ? ORDER BY trusted_name",
                r -> r.getString(1), owner.toString()));
    }
}
