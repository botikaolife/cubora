package com.mcserver.discordbot.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.blocklog.BlockLogStore;
import com.mcserver.discordbot.game.claim.ClaimStore;
import com.mcserver.discordbot.game.mail.MailStore;
import com.mcserver.discordbot.game.mod.AppealStore;
import com.mcserver.discordbot.game.mod.Sanction;
import com.mcserver.discordbot.game.mod.SanctionStore;
import com.mcserver.discordbot.game.report.ReportStore;
import com.mcserver.discordbot.game.social.SocialStore;
import com.mcserver.discordbot.game.staff.WhitelistStore;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The v10 tables, through the stores that use them. */
class BetaStoresTest {

    private Database db;
    private final UUID alex = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        db = Database.openInMemory();
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    @Test
    void bansAreFoundWhileActiveAndLiftedWithoutDeletingHistory() {
        SanctionStore s = new SanctionStore(db);
        long kick = s.add(bob, "Bob", alex, "Alex", Sanction.KICK, "spam", 100, null);
        long ban = s.add(bob, "Bob", alex, "Alex", Sanction.BAN, "grief", 100, 1_000L);
        assertTrue(ban > kick);
        assertEquals(ban, s.activeBan(bob, 500).id());
        assertNull(s.activeBan(bob, 1_000), "a temporary ban ends");
        assertEquals(1, s.unban(bob, 600, "Admin"));
        assertNull(s.activeBan(bob, 700));
        assertEquals(2, s.history(bob).size());
        assertEquals("Admin", s.get(ban).revokedBy());
        assertFalse(s.revoke(kick, 800, "Admin"), "a kick cannot be lifted");
    }

    @Test
    void mailIsCappedReadAndPruned() {
        MailStore m = new MailStore(db);
        m.send(bob, alex, "Alex", "hello", 100);
        m.send(bob, null, "Console", "restart soon", 200);
        assertEquals(2, m.unread(bob));
        List<MailStore.Mail> inbox = m.readAll(bob, 300);
        assertEquals(List.of("hello", "restart soon"), inbox.stream().map(MailStore.Mail::body).toList());
        assertEquals(0, m.unread(bob));
        m.send(bob, alex, "Alex", "new", 400);
        assertEquals(2, m.clearRead(bob), "unread mail stays");
        assertEquals(1, m.count(bob));
        assertEquals(1, m.prune(500));
        assertEquals(0, m.count(bob));
    }

    @Test
    void ignoresAndNicknamesPersist() {
        SocialStore s = new SocialStore(db);
        s.addIgnore(alex, bob, "Bob", 1);
        s.addIgnore(alex, bob, "Bobby", 2);
        assertEquals("Bobby", s.ignores(alex).get(bob));
        s.removeIgnore(alex, bob);
        assertTrue(s.ignores(alex).isEmpty());
        s.setNickname(alex, "&cAl", 1);
        assertEquals("&cAl", s.nickname(alex));
        s.setNickname(alex, null, 2);
        assertNull(s.nickname(alex));
    }

    @Test
    void appealsOpenOnceAndAreDecidedOnce() {
        AppealStore a = new AppealStore(db);
        a.add(bob, "Bob", "B3", "sorry", 100);
        assertTrue(a.hasOpen(bob, "B3"));
        long id = a.open().get(0).id();
        assertTrue(a.decide(id, true, "Admin", "ok", 200));
        assertFalse(a.decide(id, false, "Admin", null, 300), "already decided");
        assertEquals("ACCEPTED", a.get(id).status());
        assertFalse(a.hasOpen(bob, "B3"));
    }

    @Test
    void reportsAreClaimedAndClosed() {
        ReportStore r = new ReportStore(db);
        long id = r.add(alex, "Alex", bob, "Bob", "xray", "world", 1, 64, -2, 100);
        assertEquals(1, r.unresolved().size());
        assertTrue(r.claim(id, "Mod", 110));
        assertEquals("Mod", r.get(id).assignee());
        assertTrue(r.close(id, "Mod", "banned", 120));
        assertFalse(r.close(id, "Mod", "again", 130));
        assertTrue(r.unresolved().isEmpty());
        ReportStore.Report closed = r.get(id);
        assertEquals("banned", closed.resolution());
        assertEquals(-2, closed.z());
    }

    @Test
    void whitelistRequestsKeepTheirDecision() {
        WhitelistStore w = new WhitelistStore(db);
        assertTrue(w.request(bob, "Bob", 100));
        assertTrue(w.request(bob, "Bob", 110), "asking again while pending is fine");
        assertEquals(1, w.pending().size());
        assertNotNull(w.decide("bob", false, "Admin", 120));
        assertFalse(w.request(bob, "Bob", 130), "a denied request stays denied");
        assertTrue(w.pending().isEmpty());
        assertNull(w.decide("Bob", true, "Admin", 140));
    }

    @Test
    void claimsAndTrustRoundTrip() {
        ClaimStore c = new ClaimStore(db);
        ClaimStore.Claim claim = new ClaimStore.Claim("world", 3, -4, alex, "Alex", Set.of());
        assertTrue(c.add(claim, 1));
        assertFalse(c.add(new ClaimStore.Claim("world", 3, -4, bob, "Bob", Set.of()), 2), "one owner per chunk");
        c.setFlags(alex, Set.of("pvp"));
        assertEquals(Set.of("pvp"), c.all().get(0).flags());
        c.trust(alex, bob, "Bob");
        assertEquals(Set.of(bob), c.trust().get(alex));
        assertEquals(List.of("Bob"), c.trustedNames(alex));
        c.untrust(alex, bob);
        assertTrue(c.trust().isEmpty());
        c.remove("world", 3, -4);
        assertTrue(c.all().isEmpty());
    }

    @Test
    void blockLogFindsChangesAndMarksRollbacks() {
        BlockLogStore b = new BlockLogStore(db);
        b.addAll(List.of(
                new BlockLogStore.Entry(0, "world", 1, 2, 3, bob, "Bob", "BREAK", "minecraft:stone", 100, false),
                new BlockLogStore.Entry(0, "world", 1, 2, 3, bob, "Bob", "PLACE", "minecraft:tnt", 110, false),
                new BlockLogStore.Entry(0, "world", 5, 5, 5, bob, "Bob", "CONTAINER", "minecraft:chest", 120, false)));
        assertEquals(2, b.at("world", 1, 2, 3, 10).size());
        List<BlockLogStore.Entry> changes = b.byPlayer(bob, 0, 100);
        assertEquals(List.of("PLACE", "BREAK"), changes.stream().map(BlockLogStore.Entry::action).toList(), "newest first, no container opens");
        b.markRolledBack(List.of(changes.get(0).id()));
        assertEquals(1, b.byPlayer(bob, 0, 100).size());
        assertEquals(2, b.prune(115));
    }

    @Test
    void auditKeepsActionsNewestFirst() {
        AuditLog a = new AuditLog(db);
        a.write("Admin", "ban", "Bob", "grief", 100);
        a.write("Mod", "kick", "Alex", "", 110);
        assertEquals(List.of("kick", "ban"), a.recent(null, 10).stream().map(AuditLog.Entry::action).toList());
        assertEquals(List.of("ban"), a.recent("bob", 10).stream().map(AuditLog.Entry::action).toList());
        assertEquals(1, a.recent("Mod", 10).size(), "actor matches too");
    }
}
