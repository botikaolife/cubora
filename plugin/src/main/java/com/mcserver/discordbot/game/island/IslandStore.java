package com.mcserver.discordbot.game.island;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.progress.Progression;
import com.mcserver.discordbot.game.progress.RewardSpec;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Islands, their members and finished challenges. Blocking: database thread only. */
public class IslandStore {

    public record Row(long id, UUID owner, int size, boolean locked, long level, int upgrades, String home) { }

    public record Member(long island, UUID uuid, String name) { }

    public enum Upgrade { OK, NO_MONEY, CHANGED }

    private final Database db;
    private final EconomyStore economy;

    public IslandStore(Database db, EconomyStore economy) {
        this.db = db;
        this.economy = economy;
    }

    public List<Row> all() {
        return db.query("SELECT id, owner_uuid, size, locked, level, upgrades, home FROM mc_islands WHERE deleted_at IS NULL",
                r -> new Row(r.getLong(1), UUID.fromString(r.getString(2)), r.getInt(3), r.getInt(4) != 0, r.getLong(5), r.getInt(6), r.getString(7)));
    }

    public List<Member> members() {
        return db.query("SELECT island_id, uuid, name FROM mc_island_members ORDER BY joined_at, uuid",
                r -> new Member(r.getLong(1), UUID.fromString(r.getString(2)), r.getString(3)));
    }

    /**
     * Records a new island with its owner as first member and returns its number, or -1 when the player is already on
     * one, or -2 when they deleted one less than {@code waitSeconds} ago. Numbers are never reused, so a new island
     * never lands on the remains of an old one.
     */
    public long create(UUID owner, String name, int size, long waitSeconds, long now) {
        long[] out = new long[1];
        db.transaction(() -> {
            if (db.queryOne("SELECT 1 FROM mc_island_members WHERE uuid = ?", r -> r.getInt(1), owner.toString()) != null) {
                out[0] = -1;
                return;
            }
            Long deleted = db.queryOne("SELECT MAX(COALESCE(deleted_at, 0)) FROM mc_islands WHERE owner_uuid = ?", r -> r.getLong(1), owner.toString());
            if (deleted != null && deleted > 0 && now - deleted < waitSeconds) {
                out[0] = -2;
                return;
            }
            db.update("INSERT INTO mc_islands(owner_uuid, size, home, created_at) VALUES (?,?,'',?)", owner.toString(), size, now);
            out[0] = db.queryOne("SELECT last_insert_rowid()", r -> r.getLong(1));
            db.update("INSERT INTO mc_island_members(uuid, island_id, name, joined_at) VALUES (?,?,?,?)", owner.toString(), out[0], name, now);
        });
        return out[0];
    }

    /** False when the player is on an island already or this one is full. */
    public boolean join(long island, UUID uuid, String name, int max, long now) {
        boolean[] ok = new boolean[1];
        db.transaction(() -> {
            Integer n = db.queryOne("SELECT COUNT(*) FROM mc_island_members WHERE island_id = ?", r -> r.getInt(1), island);
            if (n == null || n >= max) return;
            ok[0] = db.update("INSERT OR IGNORE INTO mc_island_members(uuid, island_id, name, joined_at) VALUES (?,?,?,?)", uuid.toString(), island, name, now) > 0;
        });
        return ok[0];
    }

    public void leave(UUID uuid) {
        db.update("DELETE FROM mc_island_members WHERE uuid = ?", uuid.toString());
    }

    public void delete(long island, long now) {
        db.transaction(() -> {
            db.update("UPDATE mc_islands SET deleted_at = ? WHERE id = ?", now, island);
            db.update("DELETE FROM mc_island_members WHERE island_id = ?", island);
        });
    }

    /** Nobody has to wait for a new island after this one. */
    public void deleteAll() {
        db.transaction(() -> {
            db.update("UPDATE mc_islands SET deleted_at = 1 WHERE deleted_at IS NULL");
            db.update("DELETE FROM mc_island_members");
        });
    }

    public void setHome(long island, String home) {
        db.update("UPDATE mc_islands SET home = ? WHERE id = ?", home, island);
    }

    public void setLocked(long island, boolean locked) {
        db.update("UPDATE mc_islands SET locked = ? WHERE id = ?", locked, island);
    }

    public void setLevel(long island, long level) {
        db.update("UPDATE mc_islands SET level = ? WHERE id = ?", level, island);
    }

    /** Pays for and records one size upgrade together. */
    public Upgrade upgrade(long island, int fromUpgrades, int newSize, UUID payer, long cents) {
        Upgrade[] out = {Upgrade.CHANGED};
        db.transaction(() -> {
            Integer now = db.queryOne("SELECT upgrades FROM mc_islands WHERE id = ? AND deleted_at IS NULL", r -> r.getInt(1), island);
            if (now == null || now != fromUpgrades) return;
            if (cents > 0 && !economy.withdrawWithin(payer, cents, "ISLAND_UPGRADE", payer.toString(), "Island " + island).ok()) {
                out[0] = Upgrade.NO_MONEY;
                return;
            }
            db.update("UPDATE mc_islands SET upgrades = ?, size = ? WHERE id = ?", fromUpgrades + 1, newSize, island);
            out[0] = Upgrade.OK;
        });
        return out[0];
    }

    public Map<String, String> challengesDone(long island) {
        Map<String, String> out = new HashMap<>();
        db.query("SELECT challenge, done_by FROM mc_island_challenges WHERE island_id = ?", r -> out.put(r.getString(1), r.getString(2)), island);
        return out;
    }

    /** Marks a challenge done and pays its reward together. False when the island already did it. */
    public boolean complete(long island, String challenge, UUID player, String name, RewardSpec reward, Progression progression, long now) {
        boolean[] ok = new boolean[1];
        db.transaction(() -> {
            if (db.update("INSERT OR IGNORE INTO mc_island_challenges(island_id, challenge, done_by, done_at) VALUES (?,?,?,?)", island, challenge, name, now) == 0) return;
            progression.grantWithin(player, reward, "Island challenge " + challenge, now);
            ok[0] = true;
        });
        return ok[0];
    }

    public record Top(String owner, long level) { }

    public List<Top> top(int limit) {
        return db.query("SELECT COALESCE(m.name, i.owner_uuid), i.level FROM mc_islands i LEFT JOIN mc_island_members m ON m.uuid = i.owner_uuid"
                + " WHERE i.deleted_at IS NULL ORDER BY i.level DESC, i.id LIMIT ?", r -> new Top(r.getString(1), r.getLong(2)), limit);
    }
}
