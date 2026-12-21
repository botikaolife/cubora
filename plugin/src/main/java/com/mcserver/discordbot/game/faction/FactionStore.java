package com.mcserver.discordbot.game.faction;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.faction.FactionBook.Chunk;
import com.mcserver.discordbot.game.faction.FactionBook.Faction;
import com.mcserver.discordbot.game.faction.FactionBook.Member;
import com.mcserver.discordbot.game.faction.FactionBook.Power;
import com.mcserver.discordbot.game.faction.FactionBook.Role;

import java.util.UUID;

/** Factions on disk. Blocking: database thread only. */
public class FactionStore {

    private final Database db;
    private final EconomyStore economy;

    public FactionStore(Database db, EconomyStore economy) {
        this.db = db;
        this.economy = economy;
    }

    /** Everything, as a new book. */
    public FactionBook load() {
        FactionBook book = new FactionBook();
        db.query("SELECT id, name, home FROM mc_factions ORDER BY id", r -> book.add(r.getLong(1), r.getString(2), r.getString(3)));
        db.query("SELECT uuid, faction_id, name, role FROM mc_faction_members ORDER BY rowid", r -> {
            Faction f = book.byId(r.getLong(2));
            if (f != null) book.put(f, new Member(UUID.fromString(r.getString(1)), r.getString(3), Role.valueOf(r.getString(4))));
            return f;
        });
        db.query("SELECT world, cx, cz, faction_id FROM mc_faction_land", r -> {
            book.own(new Chunk(r.getString(1), r.getInt(2), r.getInt(3)), r.getLong(4));
            return 0;
        });
        db.query("SELECT uuid, power, updated_at FROM mc_faction_power", r -> {
            book.power(UUID.fromString(r.getString(1)), new Power(r.getInt(2), r.getLong(3)));
            return 0;
        });
        db.query("SELECT from_id, to_id, kind FROM mc_faction_relations", r -> {
            book.link(r.getLong(1), r.getLong(2), r.getString(3).equals("ALLY"));
            return 0;
        });
        return book;
    }

    /** @return the new faction's id, 0 when the name or player is taken, -1 when the founder cannot pay */
    public long create(String name, UUID founder, String founderName, long cents, long now) {
        long[] out = {0};
        db.transaction(() -> {
            if (db.queryOne("SELECT 1 FROM mc_factions WHERE name = ?", r -> 1, name) != null
                    || db.queryOne("SELECT 1 FROM mc_faction_members WHERE uuid = ?", r -> 1, founder.toString()) != null) return;
            if (cents > 0 && !economy.withdrawWithin(founder, cents, "FACTION", founder.toString(), "Faction " + name).ok()) {
                out[0] = -1;
                return;
            }
            // Never an id used before, so an old invitation cannot open a new faction.
            Long last = db.queryOne("SELECT COALESCE(MAX(id), 0) FROM mc_factions", r -> r.getLong(1));
            out[0] = Math.max(last + 1, now);
            db.update("INSERT INTO mc_factions(id, name, home, created_at) VALUES (?,?,'',?)", out[0], name, now);
            member(out[0], new Member(founder, founderName, Role.LEADER));
        });
        return out[0];
    }

    public void member(long faction, Member m) {
        db.update("INSERT INTO mc_faction_members(uuid, faction_id, name, role) VALUES (?,?,?,?)"
                        + " ON CONFLICT(uuid) DO UPDATE SET faction_id = excluded.faction_id, name = excluded.name, role = excluded.role",
                m.uuid().toString(), faction, m.name(), m.role().name());
    }

    public void transfer(long faction, Member oldLeader, Member newLeader) {
        db.transaction(() -> {
            member(faction, oldLeader);
            member(faction, newLeader);
        });
    }

    public void leave(UUID uuid) {
        db.update("DELETE FROM mc_faction_members WHERE uuid = ?", uuid.toString());
    }

    public void home(long faction, String home) {
        db.update("UPDATE mc_factions SET home = ? WHERE id = ?", home, faction);
    }

    public void own(Chunk c, long faction) {
        db.update("INSERT INTO mc_faction_land(world, cx, cz, faction_id) VALUES (?,?,?,?)"
                + " ON CONFLICT(world, cx, cz) DO UPDATE SET faction_id = excluded.faction_id", c.world(), c.x(), c.z(), faction);
    }

    public void free(Chunk c) {
        db.update("DELETE FROM mc_faction_land WHERE world = ? AND cx = ? AND cz = ?", c.world(), c.x(), c.z());
    }

    public void power(UUID uuid, Power p) {
        db.update("INSERT INTO mc_faction_power(uuid, power, updated_at) VALUES (?,?,?)"
                + " ON CONFLICT(uuid) DO UPDATE SET power = excluded.power, updated_at = excluded.updated_at", uuid.toString(), p.amount(), p.since());
    }

    /** {@code ally} null removes the row. */
    public void link(long from, long to, Boolean ally) {
        if (ally == null) db.update("DELETE FROM mc_faction_relations WHERE from_id = ? AND to_id = ?", from, to);
        else db.update("INSERT INTO mc_faction_relations(from_id, to_id, kind) VALUES (?,?,?)"
                + " ON CONFLICT(from_id, to_id) DO UPDATE SET kind = excluded.kind", from, to, ally ? "ALLY" : "ENEMY");
    }

    public void disband(long faction) {
        db.transaction(() -> {
            db.update("DELETE FROM mc_faction_members WHERE faction_id = ?", faction);
            db.update("DELETE FROM mc_faction_land WHERE faction_id = ?", faction);
            db.update("DELETE FROM mc_faction_relations WHERE from_id = ? OR to_id = ?", faction, faction);
            db.update("DELETE FROM mc_factions WHERE id = ?", faction);
        });
    }
}
