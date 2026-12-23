package com.mcserver.discordbot.game.worlds;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.SavedLocation;
import com.mcserver.discordbot.game.util.Places;

import java.util.UUID;

/** The game worlds, their switches and rules, and what players left behind in each. Blocking. */
public final class WorldStore {

    /** What a player had in a world. {@code place} and {@code bed} may be null. */
    record Kept(String data, String ender, SavedLocation place, SavedLocation bed) { }

    private static final String FEATURE = "feature:";
    private static final String RULE = "rule:";

    private final Database db;

    public WorldStore(Database db) {
        this.db = db;
    }

    void load(WorldBook book) {
        book.clear();
        for (WorldBook.Entry e : db.query("SELECT id, name, kind, world, removed FROM mc_worlds ORDER BY created_at, id", r -> {
            WorldKind kind = WorldKind.find(r.getString(3));
            return new WorldBook.Entry(r.getString(1), r.getString(2), kind == null ? WorldKind.SURVIVAL : kind, r.getString(4), r.getInt(5) == 1);
        })) book.put(e);
        db.query("SELECT world_id, key, value FROM mc_world_options", r -> {
            String key = r.getString(2);
            if (key.startsWith(FEATURE)) book.set(r.getString(1), key.substring(FEATURE.length()), !r.getString(3).equals("off"));
            else if (key.startsWith(RULE)) book.rule(r.getString(1), key.substring(RULE.length()), r.getString(3));
            return null;
        });
    }

    void save(WorldBook.Entry e, long now) {
        db.update("INSERT INTO mc_worlds(id, name, kind, world, removed, created_at) VALUES (?,?,?,?,?,?) ON CONFLICT(id) DO UPDATE SET name = excluded.name,"
                + " world = excluded.world, removed = excluded.removed", e.id(), e.name(), e.kind().id(), e.world(), e.removed(), now);
    }

    /** For a world that could not be made after all. */
    void forget(String id) {
        db.update("DELETE FROM mc_worlds WHERE id = ?", id);
        db.update("DELETE FROM mc_world_options WHERE world_id = ?", id);
    }

    void feature(String id, String module, boolean on) {
        if (on) db.update("DELETE FROM mc_world_options WHERE world_id = ? AND key = ?", id, FEATURE + module);
        else option(id, FEATURE + module, "off");
    }

    void rule(String id, String rule, String value) {
        option(id, RULE + rule, value);
    }

    private void option(String id, String key, String value) {
        db.update("INSERT INTO mc_world_options(world_id, key, value) VALUES (?,?,?) ON CONFLICT(world_id, key) DO UPDATE SET value = excluded.value", id, key, value);
    }

    // ---- players

    Kept kept(UUID player, String id) {
        return db.queryOne("SELECT data, ender, place, bed FROM mc_world_items WHERE uuid = ? AND world_id = ?",
                r -> new Kept(r.getString(1), r.getString(2), Places.read(r.getString(3)), Places.read(r.getString(4))), player.toString(), id);
    }

    /** Puts away what the player has in one world and reads what they have in the other. {@code place} null keeps the one from before. */
    Kept swap(UUID player, String from, Kept now, String to, long at) {
        Kept[] out = new Kept[1];
        db.transaction(() -> {
            db.update("INSERT INTO mc_world_items(uuid, world_id, data, ender, place, bed, saved_at) VALUES (?,?,?,?,?,?,?) ON CONFLICT(uuid, world_id) DO UPDATE SET"
                            + " data = excluded.data, ender = excluded.ender, place = CASE excluded.place WHEN '' THEN place ELSE excluded.place END, bed = excluded.bed, saved_at = excluded.saved_at",
                    player.toString(), from, now.data(), now.ender(), text(now.place()), text(now.bed()), at);
            out[0] = kept(player, to);
        });
        return out[0];
    }

    private static String text(SavedLocation at) {
        return at == null ? "" : Places.write(at);
    }
}
