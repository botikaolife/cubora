package com.mcserver.discordbot.game.clan;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.clan.ClanBook.Clan;
import com.mcserver.discordbot.game.clan.ClanBook.Flag;
import com.mcserver.discordbot.game.clan.ClanBook.Member;
import com.mcserver.discordbot.game.clan.ClanBook.Role;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.util.Money;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Clans on disk. Blocking: database thread only. A disbanded clan is kept with its member list for a while, so staff
 * can bring it back; its name and tag are free again at once.
 */
public class ClanStore {

    public enum Status { OK, NAME_TAKEN, TAG_TAKEN, IN_A_CLAN, NO_MONEY, FULL, NOT_ALLOWED, GONE }

    /** {@code value} is the new clan's id, or the bank balance afterwards. */
    public record Result(Status status, long value) {
        public boolean ok() { return status == Status.OK; }
    }

    public record LogRow(long at, String actor, String action, String detail) { }

    private final Database db;
    private final EconomyStore economy;

    public ClanStore(Database db, EconomyStore economy) {
        this.db = db;
        this.economy = economy;
    }

    /** Every clan that is not disbanded, as a new book. */
    public ClanBook load() {
        ClanBook book = new ClanBook();
        db.query("SELECT id, name, tag, description, flags, bank, xp, kills FROM mc_clans WHERE deleted_at IS NULL ORDER BY id", r -> {
            Clan c = new Clan(r.getLong(1), r.getString(2), r.getString(3));
            c.description = r.getString(4);
            for (String f : r.getString(5).split(",")) if (Flag.find(f) != null) c.flags.add(Flag.find(f));
            c.bank = r.getLong(6);
            c.xp = r.getLong(7);
            c.kills = r.getLong(8);
            return book.add(c);
        });
        db.query("SELECT uuid, clan_id, name, role FROM mc_clan_members ORDER BY joined_at, rowid", r -> {
            Clan c = book.byId(r.getLong(2));
            if (c != null) book.put(c, new Member(UUID.fromString(r.getString(1)), r.getString(3), Role.valueOf(r.getString(4))));
            return 0;
        });
        db.query("SELECT clan_id, name, place FROM mc_clan_homes ORDER BY rowid", r -> {
            Clan c = book.byId(r.getLong(1));
            if (c != null) c.homes.put(r.getString(2), r.getString(3));
            return 0;
        });
        return book;
    }

    /** Removes what was kept long enough: disbanded clans and old log lines. */
    public void prune(long clansDeletedBefore, long logBefore) {
        db.transaction(() -> {
            db.update("DELETE FROM mc_clan_homes WHERE clan_id IN (SELECT id FROM mc_clans WHERE deleted_at < ?)", clansDeletedBefore);
            db.update("DELETE FROM mc_clan_log WHERE created_at < ? OR clan_id IN (SELECT id FROM mc_clans WHERE deleted_at < ?)", logBefore, clansDeletedBefore);
            db.update("DELETE FROM mc_clans WHERE deleted_at < ?", clansDeletedBefore);
        });
    }

    private boolean nameTaken(String name, long except) {
        return db.queryOne("SELECT 1 FROM mc_clans WHERE name = ? AND deleted_at IS NULL AND id <> ?", r -> 1, name, except) != null;
    }

    private boolean tagTaken(String tag, long except) {
        return db.queryOne("SELECT 1 FROM mc_clans WHERE tag = ? AND deleted_at IS NULL AND id <> ?", r -> 1, tag, except) != null;
    }

    private Role role(long clan, UUID uuid) {
        return db.queryOne("SELECT m.role FROM mc_clan_members m JOIN mc_clans c ON c.id = m.clan_id WHERE m.uuid = ? AND m.clan_id = ? AND c.deleted_at IS NULL",
                r -> Role.valueOf(r.getString(1)), uuid.toString(), clan);
    }

    public Result create(String name, String tag, UUID founder, String founderName, long cents, long now) {
        Result[] out = new Result[1];
        db.transaction(() -> {
            if (nameTaken(name, 0)) out[0] = new Result(Status.NAME_TAKEN, 0);
            else if (tagTaken(tag, 0)) out[0] = new Result(Status.TAG_TAKEN, 0);
            else if (db.queryOne("SELECT 1 FROM mc_clan_members WHERE uuid = ?", r -> 1, founder.toString()) != null) out[0] = new Result(Status.IN_A_CLAN, 0);
            else if (cents > 0 && !economy.withdrawWithin(founder, cents, "CLAN", founder.toString(), "Clan " + name).ok()) out[0] = new Result(Status.NO_MONEY, 0);
            if (out[0] != null) return;
            // AUTOINCREMENT: an id is never used twice, so nothing kept for an old clan can reach a new one.
            db.update("INSERT INTO mc_clans(name, tag, created_at) VALUES (?,?,?)", name, tag, now);
            long id = db.queryOne("SELECT last_insert_rowid()", r -> r.getLong(1));
            member(id, new Member(founder, founderName, Role.LEADER), now);
            log(id, founderName, "create", "", now);
            out[0] = new Result(Status.OK, id);
        });
        return out[0];
    }

    /** Adds a member or changes their role or name; the date they joined stays. */
    public void member(long clan, Member m, long now) {
        db.update("INSERT INTO mc_clan_members(uuid, clan_id, name, role, joined_at) VALUES (?,?,?,?,?)"
                        + " ON CONFLICT(uuid) DO UPDATE SET clan_id = excluded.clan_id, name = excluded.name, role = excluded.role",
                m.uuid().toString(), clan, m.name(), m.role().name(), now);
    }

    public void leave(UUID uuid) {
        db.update("DELETE FROM mc_clan_members WHERE uuid = ?", uuid.toString());
    }

    /** {@code old} may be null when a clan has lost its leader. */
    public void transfer(long clan, Member old, Member next, long now) {
        db.transaction(() -> {
            if (old != null) member(clan, old, now);
            member(clan, next, now);
        });
    }

    public Result rename(long clan, String name, String tag) {
        Result[] out = new Result[1];
        db.transaction(() -> {
            if (nameTaken(name, clan)) out[0] = new Result(Status.NAME_TAKEN, 0);
            else if (tagTaken(tag, clan)) out[0] = new Result(Status.TAG_TAKEN, 0);
            else {
                int n = db.update("UPDATE mc_clans SET name = ?, tag = ? WHERE id = ? AND deleted_at IS NULL", name, tag, clan);
                out[0] = new Result(n == 1 ? Status.OK : Status.GONE, 0);
            }
        });
        return out[0];
    }

    public void describe(long clan, String description, String flags) {
        db.update("UPDATE mc_clans SET description = ?, flags = ? WHERE id = ?", description, flags, clan);
    }

    public static String flags(Clan c) {
        return String.join(",", c.flags.stream().map(Flag::key).toList());
    }

    public void home(long clan, String name, String place) {
        db.update("INSERT INTO mc_clan_homes(clan_id, name, place) VALUES (?,?,?)"
                + " ON CONFLICT(clan_id, name) DO UPDATE SET place = excluded.place", clan, name, place);
    }

    public void dropHome(long clan, String name) {
        db.update("DELETE FROM mc_clan_homes WHERE clan_id = ? AND name = ?", clan, name);
    }

    public void progress(long clan, long xp, long kills) {
        db.update("UPDATE mc_clans SET xp = xp + ?, kills = kills + ? WHERE id = ?", xp, kills, clan);
    }

    // ---- bank: the wallet and the bank move in one transaction, and the right to do it is read there too

    private long bank(long clan) {
        Long b = db.queryOne("SELECT bank FROM mc_clans WHERE id = ? AND deleted_at IS NULL", r -> r.getLong(1), clan);
        return b == null ? 0 : b;
    }

    public Result deposit(long clan, UUID who, String name, long cents, long now) {
        Result[] out = new Result[1];
        db.transaction(() -> {
            long before = bank(clan);
            if (cents <= 0 || role(clan, who) == null) out[0] = new Result(Status.NOT_ALLOWED, before);
            else if (before + cents > Money.MAX_CENTS) out[0] = new Result(Status.FULL, before);
            else if (!economy.withdrawWithin(who, cents, "CLAN_DEPOSIT", who.toString(), "Into the clan bank").ok()) out[0] = new Result(Status.NO_MONEY, before);
            else {
                db.update("UPDATE mc_clans SET bank = ? WHERE id = ?", before + cents, clan);
                log(clan, name, "deposit", Money.format(cents, ""), now);
                out[0] = new Result(Status.OK, before + cents);
            }
        });
        return out[0];
    }

    public Result withdraw(long clan, UUID who, String name, long cents, long now) {
        Result[] out = new Result[1];
        db.transaction(() -> {
            long before = bank(clan);
            Role role = role(clan, who);
            String flags = db.queryOne("SELECT flags FROM mc_clans WHERE id = ?", r -> r.getString(1), clan);
            boolean officers = flags != null && List.of(flags.split(",")).contains(Flag.OFFICER_BANK.key());
            if (cents <= 0 || role != Role.LEADER && !(role == Role.OFFICER && officers)) out[0] = new Result(Status.NOT_ALLOWED, before);
            else if (before < cents) out[0] = new Result(Status.NO_MONEY, before);
            else if (!economy.depositWithin(who, cents, "CLAN_WITHDRAW", who.toString(), "Out of the clan bank").ok()) out[0] = new Result(Status.FULL, before);
            else {
                db.update("UPDATE mc_clans SET bank = ? WHERE id = ?", before - cents, clan);
                log(clan, name, "withdraw", Money.format(cents, ""), now);
                out[0] = new Result(Status.OK, before - cents);
            }
        });
        return out[0];
    }

    // ---- ending and bringing back

    /** Ends the clan. What is in the bank goes to the leader; when their wallet cannot hold it, nothing happens. */
    public Result disband(long clan, String actor, long now) {
        Result[] out = new Result[1];
        db.transaction(() -> {
            long money = bank(clan);
            List<String> roster = db.query("SELECT uuid, role, name FROM mc_clan_members WHERE clan_id = ? ORDER BY joined_at, rowid",
                    r -> r.getString(1) + ":" + r.getString(2) + ":" + r.getString(3), clan);
            String leader = db.queryOne("SELECT uuid FROM mc_clan_members WHERE clan_id = ? AND role = 'LEADER'", r -> r.getString(1), clan);
            if (money > 0 && (leader == null || !economy.depositWithin(UUID.fromString(leader), money, "CLAN_DISBAND", actor, "Clan bank").ok())) {
                out[0] = new Result(Status.FULL, money);
                return;
            }
            db.update("DELETE FROM mc_clan_members WHERE clan_id = ?", clan);
            db.update("UPDATE mc_clans SET deleted_at = ?, bank = 0, roster = ? WHERE id = ? AND deleted_at IS NULL", now, String.join(",", roster), clan);
            log(clan, actor, "disband", roster.size() + " members", now);
            out[0] = new Result(Status.OK, money);
        });
        return out[0];
    }

    /**
     * Brings back the clan of this name that was disbanded last, with every old member who is not in another clan.
     * The bank stays empty: it was paid out. When its leader is gone, the highest member left leads.
     */
    public Result restore(String name, String actor, long now) {
        Result[] out = new Result[1];
        db.transaction(() -> {
            String[] row = db.queryOne("SELECT id, name, tag, roster FROM mc_clans WHERE name = ? AND deleted_at IS NOT NULL ORDER BY deleted_at DESC, id DESC LIMIT 1",
                    r -> new String[]{r.getString(1), r.getString(2), r.getString(3), r.getString(4)}, name);
            if (row == null) out[0] = new Result(Status.GONE, 0);
            else if (nameTaken(row[1], 0)) out[0] = new Result(Status.NAME_TAKEN, 0);
            else if (tagTaken(row[2], 0)) out[0] = new Result(Status.TAG_TAKEN, 0);
            if (out[0] != null) return;
            long id = Long.parseLong(row[0]);
            List<Member> back = new ArrayList<>();
            for (String part : row[3].split(",")) {
                String[] m = part.split(":", 3);
                if (m.length == 3 && db.queryOne("SELECT 1 FROM mc_clan_members WHERE uuid = ?", r -> 1, m[0]) == null) {
                    back.add(new Member(UUID.fromString(m[0]), m[2], Role.valueOf(m[1])));
                }
            }
            if (back.isEmpty()) {
                out[0] = new Result(Status.IN_A_CLAN, 0);
                return;
            }
            Member first = back.stream().max(java.util.Comparator.comparing(Member::role)).get();
            for (Member m : back) member(id, m == first ? new Member(m.uuid(), m.name(), Role.LEADER) : m, now);
            db.update("UPDATE mc_clans SET deleted_at = NULL, roster = '' WHERE id = ?", id);
            log(id, actor, "restore", back.size() + " members", now);
            out[0] = new Result(Status.OK, id);
        });
        return out[0];
    }

    public void log(long clan, String actor, String action, String detail, long now) {
        db.update("INSERT INTO mc_clan_log(clan_id, actor, action, detail, created_at) VALUES (?,?,?,?,?)", clan, actor, action, detail, now);
    }

    /** Newest first. */
    public List<LogRow> log(long clan, int limit, int offset) {
        return db.query("SELECT created_at, actor, action, detail FROM mc_clan_log WHERE clan_id = ? ORDER BY id DESC LIMIT ? OFFSET ?",
                r -> new LogRow(r.getLong(1), r.getString(2), r.getString(3), r.getString(4)), clan, limit, offset);
    }
}
