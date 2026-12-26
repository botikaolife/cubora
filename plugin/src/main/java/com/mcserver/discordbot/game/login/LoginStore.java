package com.mcserver.discordbot.game.login;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.login.LoginRules.Known;

import java.util.List;
import java.util.UUID;

/** The passwords, as hashes only. Blocking. */
final class LoginStore {

    /** @param uuid the account that belongs to the name, also when it once was a real Minecraft account */
    record Entry(String name, UUID uuid, String hash) { }

    static final int ALL = 0;
    static final int GROUP = 1;
    static final int OPERATOR = 2;

    private final Database db;

    LoginStore(Database db) {
        this.db = db;
    }

    Entry find(String name) {
        return db.queryOne("SELECT name, uuid, hash FROM mc_passwords WHERE key = ?",
                r -> new Entry(r.getString(1), UUID.fromString(r.getString(2)), r.getString(3)), LoginRules.key(name));
    }

    void save(Entry e, long now) {
        db.update("INSERT INTO mc_passwords(key, name, uuid, hash, set_at) VALUES (?,?,?,?,?)"
                + " ON CONFLICT(key) DO UPDATE SET name = excluded.name, uuid = excluded.uuid, hash = excluded.hash, set_at = excluded.set_at",
                LoginRules.key(e.name()), e.name(), e.uuid().toString(), e.hash(), now);
    }

    /**
     * What a name may do: {@link #ALL} it is allowed, or it registered while it had rights nobody could check, as an
     * {@link #OPERATOR} or through a {@link #GROUP}, and these wait for the owner's word.
     */
    int rights(String key) {
        Integer rights = db.queryOne("SELECT rights FROM mc_passwords WHERE key = ?", r -> r.getInt(1), key);
        return rights == null ? ALL : rights;
    }

    void rights(String key, int rights) {
        db.update("UPDATE mc_passwords SET rights = ? WHERE key = ?", rights, key);
    }

    /** Everyone who was here with this name, the last one first. */
    List<Known> seen(String name) {
        return db.query("SELECT uuid, name FROM players WHERE name = ? COLLATE NOCASE ORDER BY updated_at DESC",
                r -> new Known(UUID.fromString(r.getString(1)), r.getString(2)), name);
    }

    /** Whether someone has a permission group, so more than others may do. */
    boolean hasGroup(UUID uuid) {
        return db.queryOne("SELECT 1 FROM mc_group_members WHERE uuid = ?", r -> 1, uuid.toString()) != null;
    }
}
