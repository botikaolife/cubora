package com.mcserver.discordbot.game.mod;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModViewTest {

    private static final long NOW = 1_800_000_000L;
    private final UUID steve = UUID.randomUUID();

    private Punishment mute(long id, long createdAt, Long expiresAt, String actor) {
        return new Punishment(id, steve, "Steve", null, actor, PunishKind.MUTE, "spam", createdAt, expiresAt, null, null);
    }

    private Punishment warn(long id, long createdAt) {
        return new Punishment(id, steve, "Steve", UUID.randomUUID(), "Alex", PunishKind.WARN, "rude", createdAt, null, null, null);
    }

    @Test
    void muteNoticeSaysHowLongAndWhy() {
        assertEquals("You are muted for another 1h. Reason: spam", ModView.muteNotice(mute(1, NOW, NOW + 3_600, "Alex"), NOW));
        assertEquals("You are muted for another 30m. Reason: spam", ModView.muteNotice(mute(1, NOW, NOW + 3_600, "Alex"), NOW + 1_800));
        assertEquals("You are muted permanently. Reason: spam", ModView.muteNotice(mute(1, NOW, null, "Alex"), NOW));
    }

    @Test
    void warnNoticeCountsWarnings() {
        assertTrue(ModView.warnNotice(warn(1, NOW), 1).endsWith("(1 warning on record)"));
        assertTrue(ModView.warnNotice(warn(1, NOW), 3).endsWith("(3 warnings on record)"));
        assertTrue(ModView.warnNotice(warn(1, NOW), 1).startsWith("You were warned by Alex: rude"));
    }

    @Test
    void staffLineNamesActorTargetLengthAndReason() {
        assertEquals("Alex muted Steve for 2h: spam", ModView.staffLine(mute(1, NOW, NOW + 7_200, "Alex"), NOW));
        assertEquals("console muted Steve permanently: spam", ModView.staffLine(mute(1, NOW, null, "console"), NOW));
        assertEquals("Alex warned Steve: rude", ModView.staffLine(warn(1, NOW), NOW));
    }

    @Test
    void agoIsShortAndNeverNegative() {
        assertEquals("just now", ModView.ago(NOW, NOW - 59));
        assertEquals("just now", ModView.ago(NOW, NOW + 500), "a stamp in the future (clock moved back) is not 'in the past'");
        assertEquals("5m ago", ModView.ago(NOW, NOW - 300));
        assertEquals("1d 2h ago", ModView.ago(NOW, NOW - 93_600));
    }

    @Test
    void rowShowsTheStateOfEachPunishment() {
        assertEquals("#7 mute 1h ago by Alex: spam [permanent]", ModView.row(mute(7, NOW - 3_600, null, "Alex"), NOW));
        assertEquals("#7 mute 5m ago by Alex: spam [25m left]", ModView.row(mute(7, NOW - 300, NOW + 1_500, "Alex"), NOW));
        assertEquals("#7 mute 2h ago by Alex: spam [ended]", ModView.row(mute(7, NOW - 7_200, NOW - 3_600, "Alex"), NOW));
        assertEquals("#8 warning 1m ago by Alex: rude [active]", ModView.row(warn(8, NOW - 60), NOW));
        Punishment lifted = warn(9, NOW - 600).revoke(NOW - 60, "Bob");
        assertEquals("#9 warning 10m ago by Alex: rude [revoked by Bob]", ModView.row(lifted, NOW));
    }

    @Test
    void historyOfNothingSaysSo() {
        assertEquals(List.of("Steve has no punishments."), ModView.history("Steve", List.of(), NOW));
    }

    @Test
    void historyHasASummaryAndNewestFirst() {
        List<String> lines = ModView.history("Steve", List.of(
                warn(1, NOW - 9_000), mute(2, NOW - 5_000, NOW + 1_000, "Alex"), warn(3, NOW - 100).revoke(NOW - 50, "Bob")), NOW);
        assertEquals("Steve: 1 active mute, 1 active warning, 3 on record", lines.get(0));
        assertTrue(lines.get(1).startsWith("#3 "), lines.get(1));
        assertTrue(lines.get(2).startsWith("#2 "), lines.get(2));
        assertTrue(lines.get(3).startsWith("#1 "), lines.get(3));
        assertEquals(4, lines.size());
    }

    @Test
    void summaryPluralisesAndCountsOnlyWhatIsActive() {
        List<String> lines = ModView.history("Steve", List.of(
                mute(1, NOW - 9_000, NOW - 8_000, "Alex"), warn(2, NOW - 100), warn(3, NOW - 90)), NOW);
        assertEquals("Steve: 0 active mutes, 2 active warnings, 3 on record", lines.get(0));
    }

    @Test
    void longHistoryIsCappedWithTheCountOfTheRest() {
        List<Punishment> many = new ArrayList<>();
        for (int i = 1; i <= 14; i++) many.add(warn(i, NOW - 1_000 + i));
        List<String> lines = ModView.history("Steve", many, NOW);
        assertEquals(1 + ModView.HISTORY_ROWS + 1, lines.size());
        assertTrue(lines.get(1).startsWith("#14 "), "the newest comes first");
        assertEquals("... and 4 more", lines.get(lines.size() - 1));
        assertFalse(lines.stream().anyMatch(l -> l.startsWith("#1 ")), "the oldest rows are the ones cut");
    }

    @Test
    void sameSecondIsOrderedByIdNewestFirst() {
        List<String> lines = ModView.history("Steve", List.of(warn(5, NOW - 100), warn(6, NOW - 100)), NOW);
        assertTrue(lines.get(1).startsWith("#6 "));
        assertTrue(lines.get(2).startsWith("#5 "));
    }

    @Test
    void joinNoticeShowsMuteThenWarningsAndIsEmptyWhenClean() {
        assertEquals(List.of(), ModView.joinNotice(java.util.Optional.empty(), 0, NOW));
        assertEquals(List.of("You have 1 warning on record."), ModView.joinNotice(java.util.Optional.empty(), 1, NOW));
        assertEquals(List.of("You have 3 warnings on record."), ModView.joinNotice(java.util.Optional.empty(), 3, NOW));
        assertEquals(List.of("You are muted permanently. Reason: spam"),
                ModView.joinNotice(java.util.Optional.of(mute(1, NOW, null, "Alex")), 0, NOW));
        assertEquals(List.of("You are muted for another 1h. Reason: spam", "You have 2 warnings on record."),
                ModView.joinNotice(java.util.Optional.of(mute(1, NOW, NOW + 3_600, "Alex")), 2, NOW));
    }

    @Test
    void revokeLineNamesWhoLiftedWhatOfWhom() {
        assertEquals("Sam revoked warning #7 of Steve", ModView.revokeLine(warn(7, NOW), "Sam"));
        assertEquals("console revoked mute #3 of Steve", ModView.revokeLine(mute(3, NOW, null, "Alex"), "console"));
    }

    @Test
    void revokeNoticeForAWarningCountsWhatIsLeftAndForAMuteDoesNotPromiseChat() {
        assertEquals("A warning on your record was revoked (0 warnings left).", ModView.revokeNotice(warn(1, NOW), 0));
        assertEquals("A warning on your record was revoked (1 warning left).", ModView.revokeNotice(warn(1, NOW), 1));
        assertEquals("A warning on your record was revoked (2 warnings left).", ModView.revokeNotice(warn(1, NOW), 2));
        String mute = ModView.revokeNotice(mute(1, NOW, null, "Alex"), 5);
        assertEquals("A mute on your record was revoked.", mute);
        assertFalse(mute.contains("chat"), "another mute may still be in force");
    }

    @Test
    void nothingToRevokeSaysWhichNumber() {
        assertEquals("No punishment #42 to revoke (it does not exist or was already revoked).", ModView.nothingToRevoke(42));
    }

    @Test
    void staffLineForAWarningShowsWhoWarnedWhomAndWhy() {
        assertEquals("Alex warned Steve: rude", ModView.staffLine(warn(1, NOW), NOW));
    }

    @Test
    void freezeMessagesNameWhoDidItAndTellTheFrozenPlayerNotToLogOut() {
        assertEquals("Alex froze Steve", ModView.freezeLine("Alex", "Steve"));
        assertEquals("console unfroze Steve", ModView.unfreezeLine("console", "Steve"));
        String notice = ModView.freezeNotice("Alex");
        assertTrue(notice.contains("Alex"));
        assertTrue(notice.contains("do not log out"));
        assertEquals("You are no longer frozen.", ModView.unfreezeNotice());
    }
}
