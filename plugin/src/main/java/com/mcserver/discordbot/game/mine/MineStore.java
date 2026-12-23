package com.mcserver.discordbot.game.mine;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.economy.EconomyStore;

import java.util.List;
import java.util.UUID;

/** Mines and prison ranks. Blocking: database thread only. */
public class MineStore {

    /** Corners are inclusive and sorted: x1 is never larger than x2, and so on. */
    public record Mine(String name, String world, int x1, int y1, int z1, int x2, int y2, int z2, String fill, String rank, int minutes, String spawn) {
        public long volume() {
            return (x2 - x1 + 1L) * (y2 - y1 + 1L) * (z2 - z1 + 1L);
        }

        public boolean contains(String w, int x, int y, int z) {
            return x >= x1 && x <= x2 && y >= y1 && y <= y2 && z >= z1 && z <= z2 && world.equals(w);
        }

        public Mine with(String newFill, String newRank, int newMinutes, String newSpawn) {
            return new Mine(name, world, x1, y1, z1, x2, y2, z2, newFill, newRank, newMinutes, newSpawn);
        }
    }

    public record Standing(int tier, int prestige) { }

    public enum Status { OK, NO_MONEY, CHANGED }

    private final Database db;
    private final EconomyStore economy;

    public MineStore(Database db, EconomyStore economy) {
        this.db = db;
        this.economy = economy;
    }

    public List<Mine> all() {
        return db.query("SELECT name, world, x1, y1, z1, x2, y2, z2, fill, rank, minutes, spawn FROM mc_mines ORDER BY name",
                r -> new Mine(r.getString(1), r.getString(2), r.getInt(3), r.getInt(4), r.getInt(5), r.getInt(6), r.getInt(7), r.getInt(8),
                        r.getString(9), r.getString(10), r.getInt(11), r.getString(12)));
    }

    public void save(Mine m) {
        db.update("INSERT INTO mc_mines(name, world, x1, y1, z1, x2, y2, z2, fill, rank, minutes, spawn) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)"
                        + " ON CONFLICT(name) DO UPDATE SET fill = excluded.fill, rank = excluded.rank, minutes = excluded.minutes, spawn = excluded.spawn",
                m.name(), m.world(), m.x1(), m.y1(), m.z1(), m.x2(), m.y2(), m.z2(), m.fill(), m.rank(), m.minutes(), m.spawn());
    }

    public void delete(String name) {
        db.update("DELETE FROM mc_mines WHERE name = ?", name);
    }

    public Standing standing(UUID uuid) {
        Standing s = db.queryOne("SELECT tier, prestige FROM mc_prison_ranks WHERE uuid = ?", r -> new Standing(r.getInt(1), r.getInt(2)), uuid.toString());
        return s == null ? new Standing(0, 0) : s;
    }

    /** Moves a player from one standing to another and takes the price together. Refused when their standing is no longer {@code from}. */
    public Status advance(UUID uuid, String name, Standing from, Standing to, long cents, String note, long now) {
        Status[] out = {Status.CHANGED};
        db.transaction(() -> {
            if (!standing(uuid).equals(from)) return;
            if (cents > 0 && !economy.withdrawWithin(uuid, cents, "RANKUP", uuid.toString(), note).ok()) {
                out[0] = Status.NO_MONEY;
                return;
            }
            set(uuid, name, to, now);
            out[0] = Status.OK;
        });
        return out[0];
    }

    public void set(UUID uuid, String name, Standing to, long now) {
        db.update("INSERT INTO mc_prison_ranks(uuid, name, tier, prestige, updated_at) VALUES (?,?,?,?,?)"
                        + " ON CONFLICT(uuid) DO UPDATE SET name = excluded.name, tier = excluded.tier, prestige = excluded.prestige, updated_at = excluded.updated_at",
                uuid.toString(), name, to.tier(), to.prestige(), now);
    }

    public record Top(String name, Standing standing) { }

    public List<Top> top(int limit) {
        return db.query("SELECT name, tier, prestige FROM mc_prison_ranks ORDER BY prestige DESC, tier DESC, updated_at LIMIT ?",
                r -> new Top(r.getString(1), new Standing(r.getInt(2), r.getInt(3))), limit);
    }
}
