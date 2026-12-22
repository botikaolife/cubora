package com.mcserver.discordbot.game.ops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.ops.PersonalData.Person;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class PersonalDataTest {

    private static final UUID ANA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final Person ANA_P = new Person(ANA, "Ana", "111");

    private final Database db = Database.openInMemory();

    @AfterEach
    void close() {
        db.close();
    }

    private int count(String sql, Object... args) {
        return db.queryOne("SELECT COUNT(*) FROM " + sql, r -> r.getInt(1), args);
    }

    /** One row in {@code table}, with something in every column that needs it. */
    private void row(String table, java.util.Map<String, Object> values) {
        List<String> names = new ArrayList<>();
        List<Object> args = new ArrayList<>();
        String sql = db.queryOne("SELECT sql FROM sqlite_master WHERE name = ?", r -> r.getString(1), table);
        db.query("PRAGMA table_info(" + table + ")", r -> {
            String name = r.getString("name");
            // The first of the values that a column may have.
            java.util.regex.Matcher one = java.util.regex.Pattern.compile("\\b" + name + " IN \\('([^']+)'").matcher(sql);
            boolean needed = r.getInt("notnull") == 1 && r.getString("dflt_value") == null;
            boolean number = r.getString("type").startsWith("INT") || r.getString("type").equals("REAL");
            if (values.containsKey(name)) args.add(values.get(name));
            else if (needed && !(r.getInt("pk") == 1 && name.equals("id"))) args.add(one.find() ? one.group(1) : number ? (Object) 7 : "text");
            else return null;
            names.add(name);
            return null;
        });
        db.update("INSERT INTO " + table + "(" + String.join(", ", names) + ") VALUES (" + "?,".repeat(names.size() - 1) + "?)", args.toArray());
    }

    @Test
    void everyTableIsAccountedFor() {
        Set<String> known = new TreeSet<>(PersonalData.NOTHING);
        known.addAll(PersonalData.SPECIAL);
        for (PersonalData.Part p : PersonalData.PARTS) assertTrue(known.add(p.table), p.table + " is listed twice");
        Set<String> real = new TreeSet<>(db.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'", r -> r.getString(1)));
        assertEquals(real, known, "a new table has to be put into PersonalData");
    }

    @Test
    void nothingPersonalMeansNoColumnWithAPlayerInIt() {
        for (String table : PersonalData.NOTHING) {
            for (String column : db.query("PRAGMA table_info(" + table + ")", r -> r.getString("name"))) {
                assertFalse(column.contains("uuid") || column.equals("discord_id") || column.equals("user_id") || column.equals("owner_id") || column.equals("author_id"), table + "." + column);
            }
        }
    }

    @Test
    void copyAndDeletionWorkOnEveryTable() {
        for (PersonalData.Part p : PersonalData.PARTS) {
            java.util.Map<String, Object> v = new java.util.HashMap<>();
            for (String c : db.query("PRAGMA table_info(" + p.table + ")", r -> r.getString("name"))) {
                if (c.equals("discord_id") || c.equals("user_id") || c.equals("owner_id") || c.equals("author_id") || c.equals("host_id") || c.equals("actor_discord_id") || c.equals("actor_id")) v.put(c, "111");
                else if (c.endsWith("uuid") || c.equals("made_by") || c.equals("redeemed_by")) v.put(c, ANA.toString());
                else if (c.equals("name") || c.endsWith("_name")) v.put(c, "Ana");
            }
            if (p.table.equals("mc_life_log")) v.put("target", ANA.toString());
            if (p.table.equals("mc_friends") || p.table.equals("mc_friend_requests")) v.put(p.table.equals("mc_friends") ? "b_uuid" : "to_uuid", BOB.toString());
            for (String at : List.of("redeemed_at", "used_at", "closed_at", "revoked_at", "decided_at")) if (v.containsKey(at.replace("_at", "_by"))) v.put(at, 5);
            if (p.table.equals("mc_auctions")) v.put("bid", 5);
            if (p.table.equals("dc_tickets")) v.put("status", "CLOSED");
            if (p.table.equals("mc_islands")) v.put("deleted_at", 5);
            if (p.table.equals("mc_data_requests")) {
                v.put("kind", "EXPORT");
                v.put("status", "DONE");
            }
            if (p.table.equals("mc_group_members")) db.update("INSERT INTO mc_groups(name, created_at) VALUES ('Ana', 1)");
            row(p.table, v);
        }
        row("mc_mail", java.util.Map.of("to_uuid", ANA.toString(), "from_uuid", BOB.toString(), "from_name", "Bob"));
        row("mc_mail", java.util.Map.of("to_uuid", BOB.toString(), "from_uuid", ANA.toString(), "from_name", "Ana"));
        int titles = PersonalData.count(db, ANA_P).size();
        assertEquals(PersonalData.PARTS.size() + 2, titles, "every table finds its row");

        String copy = PersonalData.export(db, ANA_P, 1);
        assertTrue(copy.contains("\"Money\"") && copy.contains("Ana"));

        PersonalData.erase(db, ANA_P);
        for (PersonalData.Part p : PersonalData.PARTS) {
            if (p.rule == PersonalData.Rule.KEEP) continue;
            for (String c : db.query("PRAGMA table_info(" + p.table + ")", r -> r.getString("name"))) {
                assertEquals(0, count(p.table + " WHERE " + c + " IN (?, 'Ana', '111')", ANA.toString()), p.table + "." + c + " still says who it was");
            }
        }
        assertEquals(0, count("mc_mail WHERE from_name = 'Ana' OR to_uuid = ? OR from_uuid = ?", ANA.toString(), ANA.toString()));
        assertEquals(1, count("mc_mail"), "what Bob got stays his");
        assertEquals(1, count("mc_sanctions"), "a ban does not end with a deletion");
        assertEquals(1, count("eco_log"));
    }

    @Test
    void namesInsideTextsGoToo() {
        row("mc_clans", java.util.Map.of("roster", ANA + ":LEADER:Ana," + BOB + ":MEMBER:Bob", "deleted_at", 5));
        db.update("INSERT INTO mc_matches(id, arena, game, winners, players, seconds, created_at) VALUES (1, 'a', 'DUEL', 'Anabel, Ana', 2, 5, 5)");
        db.update("INSERT INTO mc_match_players(match_id, uuid, name, place) VALUES (1, ?, 'Ana', 1)", ANA.toString());
        db.update("INSERT INTO mc_ignores(owner_uuid, ignored_uuid, ignored_name, created_at) VALUES (?, ?, 'Ana', 1)", BOB.toString(), ANA.toString());
        PersonalData.erase(db, ANA_P);
        assertEquals("Anabel, deleted player", db.queryOne("SELECT winners FROM mc_matches", r -> r.getString(1)));
        assertEquals(BOB + ":MEMBER:Bob", db.queryOne("SELECT roster FROM mc_clans", r -> r.getString(1)));
        assertEquals(0, count("mc_ignores"));
    }

    @Test
    void aCopyDoesNotSayWhoReportedOrDecided() {
        db.update("INSERT INTO mc_reports(reporter_uuid, reporter_name, target_uuid, target_name, reason, status, created_at, updated_at) VALUES (?,'Bob',?,'Ana','stole','OPEN',1,1)", BOB.toString(), ANA.toString());
        db.update("INSERT INTO mc_sanctions(target_uuid, target_name, actor_name, kind, reason, created_at) VALUES (?,'Ana','Bob','KICK','spam',1)", ANA.toString());
        String copy = PersonalData.export(db, ANA_P, 1);
        assertTrue(copy.contains("spam"));
        assertFalse(copy.contains("Bob") || copy.contains("stole"), copy);
    }

    @Test
    void someoneOnlyOnDiscordIsNotMixedUpWithOthers() {
        db.update("INSERT INTO balances(uuid, balance, updated_at) VALUES (?, 5, 1)", ANA.toString());
        db.update("INSERT INTO levels(guild_id, user_id, xp) VALUES ('g', '222', 5)");
        db.update("INSERT INTO mc_data_requests(kind, uuid, name, discord_id, status, created_at) VALUES ('DELETE', '', 'x', '333', 'OPEN', 1)");
        row("mc_clans", java.util.Map.of("roster", ANA + ":LEADER:Ana", "deleted_at", 5));
        Person p = new Person(null, "zoe", "222");
        assertEquals(java.util.Map.of("Discord levels", 1), PersonalData.count(db, p));
        assertTrue(PersonalData.blockers(db, p).isEmpty());
        PersonalData.erase(db, p);
        assertEquals(0, count("levels"));
        assertEquals(1, count("balances"));
        assertEquals(1, count("mc_clans WHERE roster <> ''"));
        assertNull(new PrivacyStore(db).latest("DELETE", p));
    }

    @Test
    void approvedDeletionsRunAtTheStartUnlessSomethingIsInTheWay() throws Exception {
        Path data = Files.createTempDirectory("minecord-erase");
        PrivacyStore store = new PrivacyStore(db);
        AuditLog audit = new AuditLog(db);
        db.update("INSERT INTO balances(uuid, balance, updated_at) VALUES (?, 5, 1)", ANA.toString());
        db.update("INSERT INTO links(uuid, discord_id, linked_at) VALUES (?, '111', 1)", ANA.toString());
        db.update("INSERT INTO levels(guild_id, user_id, xp) VALUES ('g', '111', 5)");
        long id = store.add("DELETE", new Person(ANA, "Ana", ""), "OPEN", "", 10);
        Erasures.run(db, data, audit, true, null, 20, s -> { });
        assertEquals(1, count("balances"), "nobody approved it");
        assertTrue(store.move(id, "OPEN", "APPROVED", "Bob", "", 20));
        Erasures.run(db, data, audit, false, null, 25, s -> { });
        assertEquals(1, count("balances"), "the module is off");

        db.update("INSERT INTO mc_clan_members(uuid, clan_id, name, role, joined_at) VALUES (?, 1, 'Ana', 'LEADER', 1)", ANA.toString());
        Erasures.run(db, data, audit, true, null, 30, s -> { });
        assertEquals("OPEN", store.get(id).status());
        assertTrue(store.get(id).note().contains("leads a clan"));
        assertEquals(1, count("balances"));

        db.update("DELETE FROM mc_clan_members");
        store.move(id, "OPEN", "APPROVED", "Bob", "", 40);
        Erasures.run(db, data, audit, true, null, 50, s -> { });
        assertEquals(0, count("balances") + count("links") + count("levels"), "the linked Discord account counts too");
        assertEquals("DONE", store.get(id).status());
        assertEquals("", store.get(id).uuid());
        assertEquals(0, count("mc_audit WHERE target LIKE '%Ana%' OR detail LIKE '%Ana%'"));

        // A backup from before brings her back, one from after does not touch whoever came since.
        db.update("INSERT INTO balances(uuid, balance, updated_at) VALUES (?, 5, 1)", ANA.toString());
        Erasures.run(db, data, audit, true, new RestoreStep.Done("x", "Bob", 60, data), 70, s -> { });
        assertEquals(1, count("balances"));
        Erasures.run(db, data, audit, true, new RestoreStep.Done("x", "Bob", 45, data), 70, s -> { });
        assertEquals(0, count("balances"));
    }
}
