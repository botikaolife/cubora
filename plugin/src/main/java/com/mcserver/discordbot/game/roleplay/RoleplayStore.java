package com.mcserver.discordbot.game.roleplay;

import com.mcserver.discordbot.db.Database;

import java.util.List;
import java.util.UUID;

/** Roleplay characters. Blocking: database thread only. */
public class RoleplayStore {

    public record Character(long id, UUID uuid, String name, String age, String bio, boolean active) { }

    public enum Status { OK, TAKEN, LIMIT, NONE }

    private static final String COLUMNS = "SELECT id, uuid, name, age, bio, active FROM mc_characters";

    private final Database db;

    public RoleplayStore(Database db) {
        this.db = db;
    }

    private static Character read(java.sql.ResultSet r) throws java.sql.SQLException {
        return new Character(r.getLong(1), UUID.fromString(r.getString(2)), r.getString(3), r.getString(4), r.getString(5), r.getInt(6) != 0);
    }

    public List<Character> of(UUID uuid) {
        return db.query(COLUMNS + " WHERE uuid = ? ORDER BY id", RoleplayStore::read, uuid.toString());
    }

    public Character active(UUID uuid) {
        return db.queryOne(COLUMNS + " WHERE uuid = ? AND active = 1", RoleplayStore::read, uuid.toString());
    }

    /** SQLite only folds ASCII case, so names are compared here to stop "ÉMILE" copying "Émile". */
    private boolean taken(String name, long except) {
        for (Character c : db.query(COLUMNS, RoleplayStore::read)) if (c.id() != except && c.name().equalsIgnoreCase(name)) return true;
        return db.queryOne("SELECT 1 FROM players WHERE name = ? COLLATE NOCASE", r -> 1, name) != null;
    }

    /** Makes a character and plays it. */
    public Status create(UUID uuid, String name, long max, long now) {
        Status[] out = {Status.OK};
        db.transaction(() -> {
            if (of(uuid).size() >= max) out[0] = Status.LIMIT;
            else if (taken(name, -1)) out[0] = Status.TAKEN;
            else {
                db.update("UPDATE mc_characters SET active = 0 WHERE uuid = ?", uuid.toString());
                db.update("INSERT INTO mc_characters(uuid, name, active, created_at) VALUES (?,?,1,?)", uuid.toString(), name, now);
            }
        });
        return out[0];
    }

    /** Plays one of the player's characters; {@code name} null means none. */
    public Status use(UUID uuid, String name) {
        Status[] out = {Status.OK};
        db.transaction(() -> {
            Character wanted = name == null ? null : find(uuid, name);
            if (name != null && wanted == null) {
                out[0] = Status.NONE;
                return;
            }
            db.update("UPDATE mc_characters SET active = 0 WHERE uuid = ?", uuid.toString());
            if (wanted != null) db.update("UPDATE mc_characters SET active = 1 WHERE id = ?", wanted.id());
        });
        return out[0];
    }

    public Character find(UUID uuid, String name) {
        for (Character c : of(uuid)) if (c.name().equalsIgnoreCase(name)) return c;
        return null;
    }

    public Status rename(UUID uuid, String name) {
        Status[] out = {Status.OK};
        db.transaction(() -> {
            Character c = active(uuid);
            if (c == null) out[0] = Status.NONE;
            else if (taken(name, c.id())) out[0] = Status.TAKEN;
            else db.update("UPDATE mc_characters SET name = ? WHERE id = ?", name, c.id());
        });
        return out[0];
    }

    public Status age(UUID uuid, String age) {
        return db.update("UPDATE mc_characters SET age = ? WHERE uuid = ? AND active = 1", age, uuid.toString()) == 1 ? Status.OK : Status.NONE;
    }

    public Status bio(UUID uuid, String bio) {
        return db.update("UPDATE mc_characters SET bio = ? WHERE uuid = ? AND active = 1", bio, uuid.toString()) == 1 ? Status.OK : Status.NONE;
    }

    public Status delete(UUID uuid, String name) {
        Character c = find(uuid, name);
        if (c == null) return Status.NONE;
        db.update("DELETE FROM mc_characters WHERE id = ?", c.id());
        return Status.OK;
    }

    /** Staff: removes the text of a character but keeps the character. */
    public Status clear(UUID uuid, String name, String replacement) {
        Character c = find(uuid, name);
        if (c == null) return Status.NONE;
        db.update("UPDATE mc_characters SET name = ?, age = '', bio = '' WHERE id = ?", replacement, c.id());
        return Status.OK;
    }
}
