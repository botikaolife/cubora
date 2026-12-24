package com.mcserver.discordbot.game.group;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.chat.ChatFormat;
import com.mcserver.discordbot.game.group.AskLimits.Verdict;
import com.mcserver.discordbot.game.group.Privacy.Choice;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class GroupRulesTest {

    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();
    private final AtomicLong clock = new AtomicLong(1_000_000);

    @Test
    void anInvitationIsOpenOnceExpiresAndIsUsedUp() {
        AskLimits<Long> asks = new AskLimits<>(clock::get, 1000, 5000);
        assertEquals(Verdict.OK, asks.offer(a, b, 1L));
        assertEquals(Verdict.ALREADY_OPEN, asks.offer(a, b, 1L));
        assertEquals(Set.of(1L), asks.openFor(b));
        assertFalse(asks.take(b, 2L), "another group's invitation does not count");
        assertTrue(asks.take(b, 1L));
        assertFalse(asks.take(b, 1L));
        assertEquals(Verdict.OK, asks.offer(a, b, 1L));
        clock.addAndGet(1001);
        assertFalse(asks.take(b, 1L), "expired");
    }

    @Test
    void aNoHoldsForAWhileWhoeverAsks() {
        AskLimits<Long> asks = new AskLimits<>(clock::get, 1000, 5000);
        asks.offer(a, b, 1L);
        asks.decline(b, 1L);
        assertEquals(Verdict.DECLINED_RECENTLY, asks.offer(a, b, 1L));
        assertEquals(Verdict.DECLINED_RECENTLY, asks.offer(UUID.randomUUID(), b, 1L), "another officer of the same group");
        assertEquals(Verdict.DECLINED_RECENTLY, asks.offer(a, b, 2L), "a new group does not get around a no");
        assertEquals(Verdict.OK, asks.offer(UUID.randomUUID(), b, 2L));
        clock.addAndGet(5001);
        assertEquals(Verdict.OK, asks.offer(a, b, 1L));
    }

    @Test
    void onePlayerCannotAskEveryoneAtOnce() {
        AskLimits<Long> asks = new AskLimits<>(clock::get, 1000, 5000);
        for (int i = 0; i < AskLimits.PER_SENDER; i++) assertEquals(Verdict.OK, asks.offer(a, UUID.randomUUID(), 1L));
        assertEquals(Verdict.TOO_MANY, asks.offer(a, b, 1L));
        assertEquals(Verdict.OK, asks.offer(b, a, 1L), "others are not held back");
        clock.addAndGet(AskLimits.WINDOW_MILLIS + 1);
        assertEquals(Verdict.OK, asks.offer(a, b, 1L));
        assertNull(AskLimits.refusal(Verdict.OK, "x"));
    }

    @Test
    void privacyChoicesAreCheckedStoredAndDefaultToTheFirstValue() throws Exception {
        try (Database db = Database.openInMemory()) {
            Privacy p = new Privacy(db);
            assertTrue(p.allows(b, Choice.PARTY_INVITES, a));
            assertTrue(p.set(b, Choice.PARTY_INVITES, "Friends"));
            assertFalse(p.set(b, Choice.PARTY_INVITES, "whoever"));
            assertFalse(p.allows(b, Choice.PARTY_INVITES, a), "nobody is a friend while friends are off");
            p.friends((x, y) -> x.equals(b) && y.equals(a));
            assertTrue(p.allows(b, Choice.PARTY_INVITES, a));
            assertTrue(p.set(b, Choice.CLAN_INVITES, "nobody"));
            assertFalse(p.allows(b, Choice.CLAN_INVITES, a));
            assertTrue(p.set(b, Choice.CLAN_INVITES, "everyone"));
            java.util.concurrent.CountDownLatch written = new java.util.concurrent.CountDownLatch(1);
            db.async(written::countDown);
            assertTrue(written.await(5, java.util.concurrent.TimeUnit.SECONDS));

            Privacy again = new Privacy(db);
            again.load();
            assertEquals("friends", again.get(b, Choice.PARTY_INVITES));
            assertEquals("everyone", again.get(b, Choice.CLAN_INVITES));
            assertEquals(1, (int) db.queryOne("SELECT COUNT(*) FROM mc_social_privacy", r -> r.getInt(1)), "the default takes no row");
        }
    }

    @Test
    void theClanTagIsShownOnlyWhenThereIsOne() {
        assertEquals("§3[WLF] §fAlex§r: hi", ChatFormat.render("&3{clan}&f{name}: {message}", "Alex", "", "WLF", "w", "hi", false));
        assertEquals("§3§fAlex§r: hi", ChatFormat.render("&3{clan}&f{name}: {message}", "Alex", "", "", "w", "hi", false));
        assertTrue(ChatFormat.DEFAULT.contains("{team}"));
        assertEquals("§3[WLF] §fAlex§r: hi", ChatFormat.render("&3{team}&f{name}: {message}", "Alex", "", "WLF", "w", "hi", false));
    }
}
