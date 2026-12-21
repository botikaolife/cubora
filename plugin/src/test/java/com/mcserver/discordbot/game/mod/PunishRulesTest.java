package com.mcserver.discordbot.game.mod;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PunishRulesTest {

    private static final long NOW = 1_800_000_000L;
    private final UUID steve = UUID.randomUUID();

    private Punishment mute(long id, long createdAt, Long expiresAt) {
        return new Punishment(id, steve, "Steve", null, "console", PunishKind.MUTE, "spam", createdAt, expiresAt, null, null);
    }

    private Punishment warn(long id, long createdAt) {
        return new Punishment(id, steve, "Steve", UUID.randomUUID(), "Alex", PunishKind.WARN, "rude", createdAt, null, null, null);
    }

    // ---- lengths ----

    @Test
    void lengthWordsNeedAUnitOrArePermanent() {
        assertTrue(PunishRules.isLengthToken("30m"));
        assertTrue(PunishRules.isLengthToken("7D"));
        assertTrue(PunishRules.isLengthToken("perm"));
        assertTrue(PunishRules.isLengthToken("Forever"));
        assertFalse(PunishRules.isLengthToken("5"), "a bare number is part of a reason, not a 5 second mute");
        assertFalse(PunishRules.isLengthToken("spam"));
        assertFalse(PunishRules.isLengthToken(null));
        assertFalse(PunishRules.isLengthToken("1.5h"));
    }

    @Test
    void lengthIsParsedAndBounded() {
        assertEquals(1_800, PunishRules.parseLength("30m").seconds());
        assertEquals(604_800, PunishRules.parseLength("1w").seconds());
        assertEquals(60, PunishRules.parseLength("60s").seconds());
        assertTrue(PunishRules.parseLength("perm").permanent());
        assertEquals(PunishRules.PERMANENT, PunishRules.parseLength("permanent").seconds());
        assertTrue(PunishRules.parseLength("59s").error().contains("at least 1m"));
        assertTrue(PunishRules.parseLength("366d").error().contains("at most"));
        assertTrue(PunishRules.parseLength("365d").ok(), "the maximum itself is allowed");
        assertTrue(PunishRules.parseLength("60s").ok(), "the minimum itself is allowed");
        assertFalse(PunishRules.parseLength("soon").ok());
        assertFalse(PunishRules.parseLength(null).ok());
    }

    @Test
    void expiryIsNowPlusLengthOrNullForPermanent() {
        assertEquals(NOW + 3_600, PunishRules.expiresAt(NOW, 3_600));
        assertNull(PunishRules.expiresAt(NOW, PunishRules.PERMANENT));
    }

    // ---- reasons ----

    @Test
    void reasonDefaultsWhenMissingOrBlank() {
        assertEquals(PunishRules.DEFAULT_REASON, PunishRules.cleanReason(null).text());
        assertEquals(PunishRules.DEFAULT_REASON, PunishRules.cleanReason("   ").text());
        assertEquals(PunishRules.DEFAULT_REASON, PunishRules.cleanReason("§§ \t").text());
    }

    @Test
    void reasonIsCleanedNotCut() {
        assertEquals("be nice please", PunishRules.cleanReason("  be   nice\tplease \n").text());
        assertEquals("c4re4d", PunishRules.cleanReason("§c4§re§4d").text(),
                "section signs are removed so a reason cannot carry colour codes");
        assertFalse(PunishRules.cleanReason("a§cb").text().contains("§"));
        String max = "x".repeat(PunishRules.MAX_REASON);
        assertEquals(max, PunishRules.cleanReason(max).text());
        PunishRules.Reason tooLong = PunishRules.cleanReason(max + "y");
        assertFalse(tooLong.ok());
        assertTrue(tooLong.error().contains("201 of 200"));
    }

    @Test
    void reasonIsJoinedFromTheWordsAfterTheLength() {
        assertEquals("do not spam", PunishRules.reasonFrom(new String[]{"1h", "do", "not", "spam"}, 1).text());
        assertEquals(PunishRules.DEFAULT_REASON, PunishRules.reasonFrom(new String[]{"1h"}, 1).text());
        assertEquals(PunishRules.DEFAULT_REASON, PunishRules.reasonFrom(new String[0], 0).text());
    }

    // ---- /mute arguments ----

    @Test
    void muteArgsWithLengthAndReason() {
        PunishRules.MuteArgs a = PunishRules.parseMute(new String[]{"2h", "chat", "spam"}, 3_600);
        assertTrue(a.ok());
        assertEquals(7_200, a.seconds());
        assertEquals("chat spam", a.reason());
    }

    @Test
    void muteArgsWithoutLengthUseTheDefaultAndKeepTheFirstWordInTheReason() {
        PunishRules.MuteArgs a = PunishRules.parseMute(new String[]{"chat", "spam"}, 3_600);
        assertEquals(3_600, a.seconds());
        assertEquals("chat spam", a.reason());
        PunishRules.MuteArgs bare = PunishRules.parseMute(new String[]{"5", "spam"}, 3_600);
        assertEquals(3_600, bare.seconds());
        assertEquals("5 spam", bare.reason());
    }

    @Test
    void muteArgsWithNothingAreTheDefaultLengthAndReason() {
        PunishRules.MuteArgs a = PunishRules.parseMute(new String[0], 600);
        assertEquals(600, a.seconds());
        assertEquals(PunishRules.DEFAULT_REASON, a.reason());
        assertEquals(PunishRules.PERMANENT, PunishRules.parseMute(new String[]{"perm"}, 600).seconds());
        assertEquals(600, PunishRules.parseMute(null, 600).seconds());
    }

    @Test
    void muteArgsReportABadLengthOrReason() {
        PunishRules.MuteArgs shortMute = PunishRules.parseMute(new String[]{"10s", "x"}, 600);
        assertFalse(shortMute.ok());
        assertTrue(shortMute.error().contains("at least"));
        PunishRules.MuteArgs longReason = PunishRules.parseMute(new String[]{"1h", "y".repeat(300)}, 600);
        assertFalse(longReason.ok());
        assertTrue(longReason.error().contains("too long"));
    }

    // ---- punishment record ----

    @Test
    void aMuteIsActiveUntilItEndsOrIsRevoked() {
        Punishment m = mute(1, NOW, NOW + 100);
        assertTrue(m.active(NOW));
        assertTrue(m.active(NOW + 99));
        assertFalse(m.active(NOW + 100), "it ends at the stamped second");
        Punishment lifted = m.revoke(NOW + 10, "Alex");
        assertFalse(lifted.active(NOW + 11));
        assertTrue(lifted.revoked());
        assertEquals("Alex", lifted.revokedBy());
    }

    @Test
    void permanentMutesAndWarningsStayActiveUntilRevoked() {
        assertTrue(mute(1, NOW, null).active(NOW + 10_000_000));
        assertTrue(warn(2, NOW).active(NOW + 10_000_000));
        assertFalse(warn(2, NOW).revoke(NOW + 1, "Alex").active(NOW + 2));
    }

    @Test
    void revokingTwiceKeepsTheFirstRevoke() {
        Punishment once = mute(1, NOW, null).revoke(NOW + 5, "Alex");
        Punishment twice = once.revoke(NOW + 9, "Bob");
        assertEquals(NOW + 5, twice.revokedAt());
        assertEquals("Alex", twice.revokedBy());
    }

    @Test
    void invalidRecordsAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> new Punishment(1, steve, "Steve", null, "console",
                PunishKind.WARN, "r", NOW, NOW + 10L, null, null), "a warning cannot expire");
        assertThrows(IllegalArgumentException.class, () -> new Punishment(1, steve, "Steve", null, "console",
                PunishKind.MUTE, "r", NOW, NOW, null, null), "a mute must end after it starts");
        assertThrows(IllegalArgumentException.class, () -> new Punishment(1, steve, "Steve", null, "console",
                PunishKind.MUTE, " ", NOW, null, null, null), "reason is needed");
        assertThrows(IllegalArgumentException.class, () -> new Punishment(1, steve, "Steve", null, "console",
                PunishKind.MUTE, "r", NOW, null, NOW + 1, null), "revokedAt without revokedBy");
        assertThrows(NullPointerException.class, () -> new Punishment(1, null, "Steve", null, "console",
                PunishKind.MUTE, "r", NOW, null, null, null));
    }

    // ---- remaining ----

    @Test
    void remainingIsPermanentZeroOrSecondsLeft() {
        assertEquals(PunishRules.PERMANENT, PunishRules.remaining(mute(1, NOW, null), NOW));
        assertEquals(40, PunishRules.remaining(mute(1, NOW, NOW + 100), NOW + 60));
        assertEquals(0, PunishRules.remaining(mute(1, NOW, NOW + 100), NOW + 100));
        assertEquals(0, PunishRules.remaining(mute(1, NOW, null).revoke(NOW + 1, "Alex"), NOW + 2));
    }

    @Test
    void remainingNeverExceedsTheLengthThatWasGiven() {
        // Issued at NOW for 100s; the clock then jumps back a day. It must not show a day and 100s.
        assertEquals(100, PunishRules.remaining(mute(1, NOW, NOW + 100), NOW - 86_400));
    }

    // ---- which mute counts ----

    @Test
    void theLongestActiveMuteCounts() {
        Punishment shortMute = mute(1, NOW, NOW + 60);
        Punishment longMute = mute(2, NOW, NOW + 3_600);
        assertEquals(2, PunishRules.activeMute(List.of(shortMute, longMute), NOW + 1).orElseThrow().id());
        assertEquals(2, PunishRules.activeMute(List.of(longMute, shortMute), NOW + 1).orElseThrow().id());
    }

    @Test
    void aPermanentMuteBeatsATimedOne() {
        Punishment timed = mute(5, NOW, NOW + 3_600);
        Punishment perm = mute(3, NOW, null);
        assertEquals(3, PunishRules.activeMute(List.of(timed, perm), NOW + 1).orElseThrow().id());
    }

    @Test
    void revokingTheLongerMuteLeavesTheOtherInForce() {
        Punishment shortMute = mute(1, NOW, NOW + 600);
        Punishment longMute = mute(2, NOW, null).revoke(NOW + 1, "Alex");
        assertEquals(1, PunishRules.activeMute(List.of(shortMute, longMute), NOW + 2).orElseThrow().id());
    }

    @Test
    void noActiveMuteWhenEndedRevokedOrOnlyWarnings() {
        assertTrue(PunishRules.activeMute(List.of(), NOW).isEmpty());
        assertTrue(PunishRules.activeMute(List.of(mute(1, NOW, NOW + 10)), NOW + 10).isEmpty());
        assertTrue(PunishRules.activeMute(List.of(warn(1, NOW)), NOW).isEmpty());
    }

    @Test
    void equalMutesTieToTheNewest() {
        assertEquals(9, PunishRules.activeMute(List.of(mute(4, NOW, NOW + 600), mute(9, NOW, NOW + 600)), NOW + 1).orElseThrow().id());
    }

    @Test
    void warningsCountUntilRevoked() {
        List<Punishment> all = List.of(warn(1, NOW), warn(2, NOW), warn(3, NOW).revoke(NOW + 1, "Alex"), mute(4, NOW, null));
        assertEquals(2, PunishRules.activeWarnings(all, NOW + 5));
        assertEquals(0, PunishRules.activeWarnings(List.of(), NOW));
    }

    // ---- who can be punished ----

    @Test
    void yourselfAndExemptPlayersAreRefused() {
        assertEquals(PunishRules.Denial.SELF, PunishRules.deny(true, false));
        assertEquals(PunishRules.Denial.SELF, PunishRules.deny(true, true));
        assertEquals(PunishRules.Denial.EXEMPT, PunishRules.deny(false, true));
        assertEquals(PunishRules.Denial.NONE, PunishRules.deny(false, false));
        assertEquals("Steve cannot be punished.", PunishRules.Denial.EXEMPT.message("Steve"));
        assertEquals("You cannot do that to yourself.", PunishRules.Denial.SELF.message("Steve"));
    }

    // ---- default length from config.yml ----

    @Test
    void defaultLengthComesFromMinutesAndStaysInsideTheAllowedRange() {
        assertEquals(3_600, PunishRules.defaultSeconds(60));
        assertEquals(60, PunishRules.defaultSeconds(1));
        assertEquals(PunishRules.MIN_MUTE_SECONDS, PunishRules.defaultSeconds(0));
        assertEquals(PunishRules.MIN_MUTE_SECONDS, PunishRules.defaultSeconds(-5));
        assertEquals(PunishRules.MIN_MUTE_SECONDS, PunishRules.defaultSeconds(Long.MIN_VALUE));
        assertEquals(PunishRules.MAX_MUTE_SECONDS, PunishRules.defaultSeconds(525_600));
        assertEquals(PunishRules.MAX_MUTE_SECONDS, PunishRules.defaultSeconds(525_601));
        assertEquals(PunishRules.MAX_MUTE_SECONDS, PunishRules.defaultSeconds(Long.MAX_VALUE));
        // the mute the service would store for each of these must be accepted by it
        for (long minutes : new long[] {Long.MIN_VALUE, -1, 0, 1, 60, 525_600, Long.MAX_VALUE}) {
            long seconds = PunishRules.defaultSeconds(minutes);
            assertTrue(seconds >= PunishRules.MIN_MUTE_SECONDS && seconds <= PunishRules.MAX_MUTE_SECONDS, "minutes " + minutes);
        }
    }

    @Test
    void muteWithNoLengthUsesTheDefaultAndALengthOverridesIt() {
        long def = PunishRules.defaultSeconds(90);
        PunishRules.MuteArgs none = PunishRules.parseMute(new String[] {"spamming", "chat"}, def);
        assertTrue(none.ok());
        assertEquals(5_400, none.seconds());
        assertEquals("spamming chat", none.reason());
        assertEquals(7_200, PunishRules.parseMute(new String[] {"2h", "caps"}, def).seconds());
    }

    // ---- history numbers (/punishments revoke <id>) ----

    @Test
    void historyNumberIsDigitsWithAnOptionalHash() {
        assertEquals(12L, PunishRules.parseId("12").getAsLong());
        assertEquals(12L, PunishRules.parseId("#12").getAsLong());
        assertEquals(1L, PunishRules.parseId("#1").getAsLong());
        assertEquals(999_999_999_999_999_999L, PunishRules.parseId("999999999999999999").getAsLong());
    }

    @Test
    void anythingElseIsNotAHistoryNumber() {
        for (String bad : new String[]{null, "", "#", "0", "#0", "00", "-3", "+3", "1.5", "1e3", "12a", "a12", "##12", " 12", "12 ",
                "1000000000000000000", "99999999999999999999", "\u0663"}) {
            assertTrue(PunishRules.parseId(bad).isEmpty(), "should be refused: " + bad);
        }
    }
}
