package com.mcserver.discordbot.game.perm;

import com.mcserver.discordbot.db.Database;

import java.util.List;
import java.util.UUID;

/** The database side of permission groups. Blocking. */
public final class GroupStore {

    /** @param action GIVE, EXTEND, TAKE or END */
    public record Change(String name, String group, String action, String actor, String detail, long expires, long at) { }

    private final Database db;

    public GroupStore(Database db) {
        this.db = db;
    }

    public GroupBook load() {
        GroupBook book = new GroupBook();
        db.query("SELECT name, weight, prefix, suffix, parents, everyone FROM mc_groups", r -> {
            GroupBook.Group g = new GroupBook.Group(r.getString(1), r.getInt(2));
            g.prefix = r.getString(3);
            g.suffix = r.getString(4);
            for (String p : r.getString(5).split(" ")) if (!p.isEmpty()) g.parents.add(p);
            g.everyone = r.getInt(6) == 1;
            book.add(g);
            return g;
        });
        db.query("SELECT group_name, node, world, allow FROM mc_group_rules", r -> {
            book.group(r.getString(1)).put(new GroupBook.Rule(r.getString(2), r.getString(3), r.getInt(4) == 1));
            return 0;
        });
        db.query("SELECT uuid, name, group_name, given_by, reason, given_at, expires_at FROM mc_group_members", r -> {
            book.put(new GroupBook.Member(UUID.fromString(r.getString(1)), r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getLong(6), r.getLong(7)));
            return 0;
        });
        return book;
    }

    public void save(String name, int weight, String prefix, String suffix, String parents, boolean everyone, long now) {
        db.update("INSERT INTO mc_groups(name, weight, prefix, suffix, parents, everyone, created_at) VALUES (?,?,?,?,?,?,?) ON CONFLICT(name) DO UPDATE SET"
                + " weight = excluded.weight, prefix = excluded.prefix, suffix = excluded.suffix, parents = excluded.parents, everyone = excluded.everyone",
                name, weight, prefix, suffix, parents, everyone, now);
    }

    public void delete(String name) {
        db.update("DELETE FROM mc_groups WHERE name = ?", name);
    }

    public void put(String group, GroupBook.Rule r) {
        db.update("INSERT INTO mc_group_rules(group_name, node, world, allow) VALUES (?,?,?,?) ON CONFLICT(group_name, node, world) DO UPDATE SET allow = excluded.allow",
                group, r.node(), r.world(), r.allow());
    }

    public void remove(String group, String node, String world) {
        db.update("DELETE FROM mc_group_rules WHERE group_name = ? AND node = ? AND world = ?", group, node, world);
    }

    public void put(GroupBook.Member m, String action, String actor, long now) {
        db.transaction(() -> {
            db.update("INSERT INTO mc_group_members(uuid, name, group_name, given_by, reason, given_at, expires_at) VALUES (?,?,?,?,?,?,?) ON CONFLICT(uuid, group_name) DO UPDATE SET"
                            + " name = excluded.name, given_by = excluded.given_by, reason = excluded.reason, expires_at = excluded.expires_at",
                    m.uuid().toString(), m.name(), m.group(), m.by(), m.reason(), m.since(), m.expires());
            log(m, action, actor, m.reason(), now);
        });
    }

    public void take(GroupBook.Member m, String action, String actor, String detail, long now) {
        db.transaction(() -> {
            db.update("DELETE FROM mc_group_members WHERE uuid = ? AND group_name = ?", m.uuid().toString(), m.group());
            log(m, action, actor, detail, now);
        });
    }

    private void log(GroupBook.Member m, String action, String actor, String detail, long now) {
        db.update("INSERT INTO mc_group_log(uuid, name, group_name, action, actor, detail, expires_at, created_at) VALUES (?,?,?,?,?,?,?,?)",
                m.uuid().toString(), m.name(), m.group(), action, actor, detail, m.expires(), now);
    }

    /** Newest first. */
    public List<Change> history(UUID uuid, int limit) {
        return db.query("SELECT name, group_name, action, actor, detail, expires_at, created_at FROM mc_group_log WHERE uuid = ? ORDER BY id DESC LIMIT ?",
                r -> new Change(r.getString(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getLong(6), r.getLong(7)), uuid.toString(), limit);
    }
}
