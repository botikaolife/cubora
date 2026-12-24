package com.mcserver.discordbot.game.hub;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.SavedLocation;
import com.mcserver.discordbot.game.util.Places;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The hub's places, figures and parkour records. Blocking: database thread, or while the module starts. */
public final class HubStore {

    /** A player's best run in the endless parkour. */
    public record Best(UUID uuid, String name, int jumps) { }

    private final Database db;

    public HubStore(Database db) {
        this.db = db;
    }

    // ---- single values: where the hub is, where the parkour starts, whether the ready-made hub stands

    public String get(String key) {
        return db.queryOne("SELECT value FROM mc_hub WHERE key = ?", r -> r.getString(1), key);
    }

    public void put(String key, String value) {
        db.update("INSERT INTO mc_hub(key, value) VALUES (?,?) ON CONFLICT(key) DO UPDATE SET value = excluded.value", key, value);
    }

    public void remove(String key) {
        db.update("DELETE FROM mc_hub WHERE key = ?", key);
    }

    // ---- figures

    /** A figure whose row can't be read any more is left out. */
    public List<HubNpc> npcs() {
        List<HubNpc> out = new ArrayList<>();
        for (HubNpc n : db.query("SELECT id, look, action, name, about, place, pad, hidden FROM mc_hub_npcs ORDER BY id", r -> new HubNpc(r.getString(1), r.getString(2),
                HubAction.parse(r.getString(3)), r.getString(4), r.getString(5), Places.read(r.getString(6)), r.getInt(7), r.getInt(8) == 1))) {
            if (n.action() != null && n.place() != null) out.add(n);
        }
        return out;
    }

    public void save(HubNpc n) {
        db.update("INSERT INTO mc_hub_npcs(id, look, action, name, about, place, pad, hidden) VALUES (?,?,?,?,?,?,?,?) ON CONFLICT(id) DO UPDATE SET look = excluded.look,"
                        + " action = excluded.action, name = excluded.name, about = excluded.about, place = excluded.place, pad = excluded.pad, hidden = excluded.hidden",
                n.id(), n.look(), n.action().text(), n.name(), n.about(), Places.write(n.place()), n.pad(), n.hidden());
    }

    public void delete(String id) {
        db.update("DELETE FROM mc_hub_npcs WHERE id = ?", id);
    }

    // ---- where players were before they came to the hub

    public SavedLocation place(UUID player) {
        return Places.read(db.queryOne("SELECT place FROM mc_hub_places WHERE uuid = ?", r -> r.getString(1), player.toString()));
    }

    public void place(UUID player, SavedLocation at) {
        db.update("INSERT INTO mc_hub_places(uuid, place) VALUES (?,?) ON CONFLICT(uuid) DO UPDATE SET place = excluded.place", player.toString(), Places.write(at));
    }

    // ---- parkour

    /** The best runs, best first. Who reached a number first stands before others with the same. */
    public List<Best> top(int n) {
        return db.query("SELECT uuid, name, best FROM mc_hub_runs WHERE best > 0 ORDER BY best DESC, best_at, uuid LIMIT ?",
                r -> new Best(UUID.fromString(r.getString(1)), r.getString(2), r.getInt(3)), n);
    }

    public int best(UUID player) {
        Integer best = db.queryOne("SELECT best FROM mc_hub_runs WHERE uuid = ?", r -> r.getInt(1), player.toString());
        return best == null ? 0 : best;
    }

    public void ran(UUID player, String name, int jumps, long now) {
        db.update("INSERT INTO mc_hub_runs(uuid, name, best, best_at, runs, jumps) VALUES (?,?,?,?,1,?) ON CONFLICT(uuid) DO UPDATE SET name = excluded.name,"
                        + " best_at = CASE WHEN excluded.best > best THEN excluded.best_at ELSE best_at END, best = MAX(best, excluded.best),"
                        + " runs = runs + 1, jumps = jumps + excluded.jumps",
                player.toString(), name, jumps, now, jumps);
    }

    /** Parkour blocks that stand right now, so a crash leaves none behind. */
    public void standing(String world, JumpCourse.Cell c, boolean stands) {
        if (stands) db.update("INSERT INTO mc_hub_blocks(world, x, y, z) VALUES (?,?,?,?) ON CONFLICT DO NOTHING", world, c.x(), c.y(), c.z());
        else db.update("DELETE FROM mc_hub_blocks WHERE world = ? AND x = ? AND y = ? AND z = ?", world, c.x(), c.y(), c.z());
    }

    public List<JumpCourse.Cell> standing(String world) {
        return db.query("SELECT x, y, z FROM mc_hub_blocks WHERE world = ?", r -> new JumpCourse.Cell(r.getInt(1), r.getInt(2), r.getInt(3)), world);
    }
}
