package com.mcserver.discordbot.game.ops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class OpsStoresTest {

    private static final long DAY = 86_400;
    private static final long NOW = 1_790_000_000L;
    private static final UUID ANA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    private final Database db = Database.openInMemory();
    private final OpsStore ops = new OpsStore(db);
    private final SecurityStore security = new SecurityStore(db);

    @AfterEach
    void close() {
        db.close();
    }

    private void sanction(UUID target, String name, String by, String kind, long at, Long expires, Long revoked) {
        db.update("INSERT INTO mc_sanctions(target_uuid, target_name, actor_name, kind, reason, created_at, expires_at, revoked_at, revoked_by) VALUES (?,?,?,?,'why',?,?,?,?)", target.toString(), name, by, kind, at, expires, revoked,
                revoked == null ? null : "Ana");
    }

    @Test
    void anOpenSignalIsNotRaisedTwiceAndIsDecidedOnce() {
        OpsStore.Signal s = ops.raise("BURST", "Ana", "text", true, DAY, NOW);
        assertNotNull(s);
        assertNull(ops.raise("BURST", "ana", "text", true, DAY, NOW + 10 * DAY), "still open");
        assertTrue(ops.decide(s.id(), true, "Bob", "fine", NOW));
        assertFalse(ops.decide(s.id(), false, "Ana", "", NOW), "already handled");
        assertEquals("HANDLED", ops.signal(s.id()).status());
        assertNull(ops.raise("BURST", "Ana", "text", true, DAY, NOW + 5));
        assertNotNull(ops.raise("BURST", "Ana", "text", true, DAY, NOW + 2 * DAY));
        assertEquals("NOTE", ops.raise("LAG", "lag", "slow", false, 0, NOW).status());
        assertEquals(1, ops.open(10).size());
        assertEquals("Ana", s.about());
        assertEquals("Ana", ops.raise("ACCESS", "Ana: 42", "", true, 0, NOW).about());
        assertEquals("", ops.raise("REPORTS", "Bob 7", "", true, 0, NOW).about(), "a player who was reported is not the one to ask");
    }

    @Test
    void remembersWhoMayDoWhatAndWhenItChanged() {
        assertNull(security.see(ANA, "Ana", "", true, NOW), "players are not listed");
        assertNull(security.access(ANA));
        assertEquals("", security.see(ANA, "Ana", "mod.ban", true, NOW));
        assertNull(security.see(ANA, "Ana", "mod.ban", true, NOW + 5));
        assertEquals("mod.ban", security.see(ANA, "Ana", "op", true, NOW + 10));
        assertEquals("never looked at", security.access(ANA).due(NOW + 10, 90, 30));
        assertFalse(security.reviewed(ANA, "mod.ban", "Bob", NOW + 11), "it is not what was shown any more");
        assertTrue(security.reviewed(ANA, "op", "Bob", NOW + 11));
        assertNull(security.access("ana").due(NOW + 12, 90, 30));
        assertNotNull(security.access(ANA).due(NOW + 31 * DAY, 90, 30), "away for a month");
        assertNotNull(security.access(ANA).due(NOW + 91 * DAY, 90, 3000), "long ago");
        assertEquals("op", security.see(ANA, "Ana", "", true, NOW + 20));
        assertTrue(security.staff().isEmpty());
    }

    @Test
    void sensitiveActionsWaitUntilSomeoneTicksThemOff() {
        AuditLog audit = new AuditLog(db);
        audit.write("Ana", "ban", "Bob", "", NOW);
        audit.write("minecord", "ban", "Bob", "", NOW);
        audit.write("Ana", "mail", "Bob", "", NOW);
        audit.write("Ana", "backup.delete", "x", "", NOW - 30 * DAY);
        List<AuditLog.Entry> waiting = security.waiting("ban,backup.*", NOW - DAY);
        assertEquals(List.of("ban"), waiting.stream().map(AuditLog.Entry::action).toList());
        assertTrue(security.tick(waiting.get(0).id(), "Bob", "", NOW));
        assertFalse(security.tick(waiting.get(0).id(), "Bob", "", NOW));
        assertTrue(security.waiting("ban,backup.*", NOW - DAY).isEmpty());
    }

    @Test
    void countsWhatLooksOdd() {
        for (int i = 0; i < 3; i++) sanction(BOB, "Bob", "Ana", "KICK", NOW, null, null);
        db.update("INSERT INTO mod_actions(guild_id, user_id, type, reason, moderator, created_at) VALUES ('g','u','WARN','','AutoMod', ?)", java.time.Instant.ofEpochSecond(NOW).toString());
        assertEquals(List.of(new SecurityStore.Count("Ana", 3)), security.busy(NOW - 600, 3));
        assertEquals(4, ops.punishments(NOW - 600));
        assertTrue(security.busy(NOW + 1, 1).isEmpty());

        for (UUID who : List.of(ANA, ANA, UUID.randomUUID())) {
            db.update("INSERT INTO mc_reports(reporter_uuid, reporter_name, target_uuid, target_name, reason, status, created_at, updated_at) VALUES (?,'x',?,'Bob','why','OPEN',?,?)", who.toString(), BOB.toString(), NOW, NOW);
        }
        assertEquals(List.of(new SecurityStore.Count("Bob", 2)), security.reported(NOW - DAY, 2), "two people, not three reports");

        db.update("INSERT INTO players(uuid, name, updated_at) VALUES (?, 'Ana', 1)", ANA.toString());
        for (String type : List.of("ADMIN_GIVE", "SET", "PAY")) db.update("INSERT INTO eco_log(created_at, type, from_uuid, to_uuid, amount, actor, note) VALUES (?,?,'',?,50000,?,'')", NOW, type, BOB.toString(), ANA.toString());
        assertEquals(List.of(new SecurityStore.Count("Ana", 100000)), security.generous(NOW - DAY, 100000));
        assertTrue(security.generous(NOW - DAY, 100001).isEmpty());
    }

    @Test
    void onlyActiveBansMakeAnAddressASignal() {
        sanction(BOB, "Bob", "Ana", "BAN", NOW, null, null);
        assertTrue(security.sharedWithBanned("m1", BOB, NOW).isEmpty());
        assertEquals(List.of("Bob"), security.sharedWithBanned("m1", ANA, NOW));
        assertTrue(security.sharedWithBanned("m2", ANA, NOW).isEmpty());
        db.update("UPDATE mc_sanctions SET revoked_at = 1, revoked_by = 'Ana'");
        assertTrue(security.sharedWithBanned("m1", ANA, NOW).isEmpty());
        security.forgetAddresses(NOW + 1);
        sanction(BOB, "Bob", "Ana", "BAN", NOW, null, null);
        assertTrue(security.sharedWithBanned("m1", ANA, NOW).isEmpty(), "forgotten");
    }

    @Test
    void retentionKeepsWhatStillCounts() {
        long old = NOW - 400 * DAY;
        sanction(BOB, "Bob", "Ana", "BAN", old, null, null);
        sanction(BOB, "Bob", "Ana", "BAN", old, NOW + DAY, null);
        sanction(BOB, "Bob", "Ana", "BAN", old, old + DAY, null);
        sanction(BOB, "Bob", "Ana", "BAN", old, null, old + 5);
        sanction(BOB, "Bob", "Ana", "KICK", old, null, null);
        sanction(BOB, "Bob", "Ana", "KICK", NOW, null, null);
        new AuditLog(db).write("Ana", "ban", "Bob", "", old);
        assertTrue(Retention.clean(db, k -> 0, NOW).isEmpty(), "no limit, nothing goes");
        Map<String, Integer> seen = Retention.preview(db, k -> k.equals("privacy.keep-punishment-days") ? 365 : 0, NOW);
        assertEquals(3, seen.get("kicks and bans that are over"));
        assertEquals(6, ops.count("SELECT COUNT(*) FROM mc_sanctions"), "looking deletes nothing");
        assertEquals(seen, Retention.clean(db, k -> k.equals("privacy.keep-punishment-days") ? 365 : 0, NOW));
        assertEquals(3, ops.count("SELECT COUNT(*) FROM mc_sanctions"));
        assertEquals(1, ops.count("SELECT COUNT(*) FROM mc_audit"));
        assertEquals(12, Retention.clean(db, k -> 1, NOW).size() - 1, "every rule is good SQL");
    }
}
