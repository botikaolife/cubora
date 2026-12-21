package com.mcserver.discordbot.game.announce;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnnounceServiceTest {

    private static final Predicate<Announcement> ANYONE = a -> true;

    private static String next(AnnounceService s) {
        Announcement a = s.next(bound -> 0, ANYONE);
        return a == null ? null : a.text();
    }

    @Test
    void startsWithNoMessagesTheDefaultIntervalAndOrder() {
        AnnounceService s = new AnnounceService();
        assertEquals(List.of(), s.settings().messages());
        assertEquals(AnnounceRules.DEFAULT_INTERVAL_SECONDS, s.settings().intervalSeconds());
        assertEquals(AnnounceMode.ORDER, s.settings().mode());
        assertNull(next(s), "nothing to send");
    }

    @Test
    void aMissingListAndMissingValuesGiveNoMessagesAndNoProblems() {
        AnnounceService s = new AnnounceService();
        AnnounceService.Configured c = s.configure(null, AnnounceRules.DEFAULT_INTERVAL_SECONDS, null);
        assertEquals(List.of(), c.settings().messages());
        assertEquals(List.of(), c.problems());
        assertEquals(AnnounceMode.ORDER, c.settings().mode());
    }

    @Test
    void sendsInListOrderThenWrapsAround() {
        AnnounceService s = new AnnounceService();
        s.configure(List.of("one", "two", "three"), 60, "order");
        assertEquals(List.of("one", "two", "three", "one", "two"),
                List.of(next(s), next(s), next(s), next(s), next(s)));
    }

    @Test
    void aReloadThatLeavesTheListAloneKeepsTheRotationWhereItWas() {
        AnnounceService s = new AnnounceService();
        s.configure(List.of("one", "two", "three"), 60, "order");
        assertEquals("one", next(s));
        s.configure(List.of("one", "two", "three"), 120, "order"); // only the interval changed
        assertEquals("two", next(s));
    }

    @Test
    void aChangedListStartsAgainFromTheFirstMessage() {
        AnnounceService s = new AnnounceService();
        s.configure(List.of("one", "two", "three"), 60, "order");
        next(s);
        next(s);
        s.configure(List.of("one", "two", "three", "four"), 60, "order");
        assertEquals("one", next(s));
    }

    @Test
    void randomModeNeverRepeatsTheLastMessage() {
        AnnounceService s = new AnnounceService();
        s.configure(List.of("a", "b", "c"), 60, "random");
        String last = null;
        for (int i = 0; i < 60; i++) {
            final int roll = i;
            Announcement a = s.next(bound -> roll % bound, ANYONE);
            assertNotNull(a);
            if (last != null) assertTrue(!a.text().equals(last), "repeated " + last + " at " + i);
            last = a.text();
        }
    }

    @Test
    void aMessageNobodyCanSeeIsSkippedAndTheRotationDoesNotAdvancePastIt() {
        AnnounceService s = new AnnounceService();
        s.configure(List.of("public", Map.of("text", "staff", "permission", "minecord.activity")), 60, "order");
        Predicate<Announcement> nonStaff = a -> a.permission() == null;
        assertEquals("public", s.next(b -> 0, nonStaff).text());
        assertEquals("public", s.next(b -> 0, nonStaff).text(), "staff message skipped, so public again");
        assertEquals("staff", s.next(b -> 0, ANYONE).text(), "rotation was left at public, so staff is next");
    }

    @Test
    void nobodyAbleToSeeAnythingSendsNothingAndKeepsTheRotation() {
        AnnounceService s = new AnnounceService();
        s.configure(List.of("one", "two"), 60, "order");
        assertEquals("one", next(s));
        assertNull(s.next(b -> 0, a -> false));
        assertEquals("two", next(s));
    }

    @Test
    void anUnreadableMessageIsSkippedAndNamedAndTheOthersStillCount() {
        AnnounceService s = new AnnounceService();
        AnnounceService.Configured c = s.configure(List.of("fine", Map.of("text", "x", "colour", "red"), "also fine"), 60, "order");
        assertEquals(2, c.settings().messages().size());
        assertEquals(1, c.problems().size());
        assertTrue(c.problems().get(0).startsWith("Message 2"), c.problems().toString());
        assertEquals(c.problems(), s.problems());
    }

    @Test
    void anUnknownModeAndAnOutOfRangeIntervalAreUsedSafelyAndReported() {
        AnnounceService s = new AnnounceService();
        AnnounceService.Configured c = s.configure(List.of("one"), 5, "shuffle");
        assertEquals(AnnounceMode.ORDER, c.settings().mode());
        assertEquals(AnnounceRules.MIN_INTERVAL_SECONDS, c.settings().intervalSeconds());
        assertEquals(List.of(AnnounceView.unknownMode("shuffle"), AnnounceView.intervalOutOfRange(5, 30)), c.problems());
        AnnounceService.Configured high = s.configure(List.of("one"), 999_999, "order");
        assertEquals(AnnounceRules.MAX_INTERVAL_SECONDS, high.settings().intervalSeconds());
        assertEquals(List.of(AnnounceView.intervalOutOfRange(999_999, AnnounceRules.MAX_INTERVAL_SECONDS)), high.problems());
    }

    @Test
    void theCleanedUpConfigReplacesTheOldProblems() {
        AnnounceService s = new AnnounceService();
        s.configure(List.of("one"), 5, "shuffle");
        assertEquals(2, s.problems().size());
        s.configure(List.of("one"), 60, "random");
        assertEquals(List.of(), s.problems());
    }

    @Test
    void viewHelpersSayWhatWasUsed() {
        assertEquals("mode \"shuffle\" is not order or random, so order is used.", AnnounceView.unknownMode("shuffle"));
        assertEquals("interval-seconds 5 is outside 30 to 86400, so 30 is used.", AnnounceView.intervalOutOfRange(5, 30));
        assertEquals("...and 2 more. See the console.", AnnounceView.moreProblems(2));
        assertEquals("...and 1 more message in config.yml.", AnnounceView.moreMessages(1));
        assertEquals("...and 3 more messages in config.yml.", AnnounceView.moreMessages(3));
    }
}
