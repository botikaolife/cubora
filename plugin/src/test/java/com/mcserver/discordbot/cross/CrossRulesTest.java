package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.cross.SyncRule.Direction;
import com.mcserver.discordbot.cross.SyncRule.State;
import com.mcserver.discordbot.game.mod.PunishRules;
import com.mcserver.discordbot.linking.LinkRules;
import com.mcserver.discordbot.linking.LinkStore.HistoryRow;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CrossRulesTest {

    private static final boolean[] BOTH = {false, true};

    @Test
    void syncSettlesAfterOneStepFromEveryStartSoTheSidesNeverChaseEachOther() {
        for (Direction dir : Direction.values()) for (boolean writable : BOTH) for (boolean mc0 : BOTH) for (boolean dc0 : BOTH) {
            for (int p = -1; p < 8; p++) {
                State prev = p < 0 ? null : new State((p & 1) > 0, (p & 2) > 0, (p & 4) > 0);
                boolean mc = mc0;
                boolean dc = dc0;
                SyncRule.Decision first = null;
                for (int step = 0; step < 5; step++) {
                    SyncRule.Decision d = SyncRule.decide(dir, prev, mc, dc, writable);
                    prev = new State(mc, dc, d.member());
                    if (dir != Direction.TO_MINECRAFT) dc = d.discord();
                    if (writable && dir != Direction.TO_DISCORD) mc = d.minecraft(); // a rank's native state is not ours to change
                    if (first == null) first = d;
                    assertEquals(first, d, dir + " writable=" + writable + " mc=" + mc0 + " dc=" + dc0 + " prev=" + p + " step " + step);
                }
            }
        }
    }

    @Test
    void firstLookNeverTakesAnythingAwayAndLaterChangesTravel() {
        assertTrue(SyncRule.decide(Direction.BOTH, null, false, true, true).minecraft());
        assertTrue(SyncRule.decide(Direction.BOTH, null, true, false, true).discord());
        State together = new State(true, true, true);
        assertFalse(SyncRule.decide(Direction.BOTH, together, false, true, true).discord(), "taken away in Minecraft");
        assertFalse(SyncRule.decide(Direction.BOTH, together, true, false, true).minecraft(), "taken away on Discord");
        assertTrue(SyncRule.decide(Direction.BOTH, together, true, false, false).discord(), "a permissions plugin still gives the rank, so the role returns");
        assertTrue(SyncRule.decide(Direction.BOTH, new State(false, true, false), true, false, true).member(), "Minecraft wins when both changed");
        assertTrue(SyncRule.decide(Direction.BOTH, new State(true, false, true), true, false, true).discord(), "a role that failed to be given is tried again");
    }

    @Test
    void rolesOnlyGivePlainAllowListedPermissions() {
        String allow = "minecord.homes., minecord.rtp.free";
        assertNull(SyncRule.permissionProblem("minecord.homes.10", allow));
        assertNull(SyncRule.permissionProblem("minecord.rtp.free", allow));
        for (String bad : List.of("minecord.*", "*", "minecord.homes.bypass-worlds", "minecord.rtp.freely", "minecord.admin", "op", "", "minecord.homes.")) {
            assertNotNull(SyncRule.permissionProblem(bad, allow), bad);
        }
        for (String bad : List.of("minecord.admin", "minecord.settings.edit", "minecord.staff.vanish", "minecord.mod.exempt", "minecord.rank.owner", "x.bypass", "minecord.*")) {
            assertNotNull(SyncRule.permissionProblem(bad, bad + ",minecord.,x."), bad + " stays refused even when listed");
        }
        assertNotNull(SyncRule.permissionProblem("minecord.homes.5", ""));
    }

    @Test
    void relinkingToSomebodyElseWaitsButTheSamePairDoesNot() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        List<HistoryRow> h = List.of(new HistoryRow(2, a, "1", "UNLINK", "self", 150), new HistoryRow(1, a, "1", "LINK", "self", 100));
        assertEquals(0, LinkRules.relinkWait(h, a, "1", 200, 3600));
        assertEquals(3500, LinkRules.relinkWait(h, a, "2", 200, 3600));
        assertEquals(3500, LinkRules.relinkWait(h, b, "1", 200, 3600));
        assertEquals(0, LinkRules.relinkWait(h, a, "2", 3700, 3600));
        assertEquals(0, LinkRules.relinkWait(h, a, "2", 200, 0));
        assertEquals(0, LinkRules.relinkWait(List.of(new HistoryRow(3, a, "1", "STAFF_UNLINK", "x", 160), h.get(1)), a, "2", 200, 3600));
        assertEquals(0, LinkRules.relinkWait(List.of(), a, "2", 200, 3600));
    }

    @Test
    void punishmentsAreConvertedToWhatTheOtherSideAccepts() {
        assertEquals("BAN", ModSyncRules.kindOf("MASSBAN"));
        assertNull(ModSyncRules.kindOf("SOFTBAN"), "a softban is lifted at once, so it is never copied");
        assertNull(ModSyncRules.kindOf("KICK"));
        assertEquals(ModSyncRules.MAX_TIMEOUT_SECONDS, ModSyncRules.timeoutSeconds(null, 5));
        assertEquals(60, ModSyncRules.timeoutSeconds(160L, 100));
        assertEquals(0, ModSyncRules.timeoutSeconds(90L, 100));
        assertEquals(PunishRules.MIN_MUTE_SECONDS, ModSyncRules.muteSeconds(1L));
        assertEquals(PunishRules.MAX_MUTE_SECONDS, ModSyncRules.muteSeconds(Long.MAX_VALUE));
        String longReason = ModSyncRules.reason("Discord: ", "x\n\u00a7c".repeat(200));
        assertTrue(PunishRules.cleanReason(longReason).ok());
        assertFalse(longReason.contains("\u00a7") || longReason.contains("\n"));
        assertEquals(PunishRules.DEFAULT_REASON, ModSyncRules.reason("", null));
    }

    @Test
    void notificationsFollowTheChoiceThenTheDefaultAndRespectQuietHours() {
        assertFalse(NotifyRules.wanted(null, false, true));
        assertTrue(NotifyRules.wanted(null, true, true));
        assertFalse(NotifyRules.wanted(false, true, true));
        assertFalse(NotifyRules.wanted(true, true, false), "the owner's switch wins");
        assertTrue(NotifyRules.quiet(22, 7, 23) && NotifyRules.quiet(22, 7, 0) && NotifyRules.quiet(22, 7, 6));
        assertFalse(NotifyRules.quiet(22, 7, 7) || NotifyRules.quiet(22, 7, 12) || NotifyRules.quiet(null, null, 3) || NotifyRules.quiet(5, 5, 5));
        assertTrue(NotifyRules.quiet(1, 5, 1) && !NotifyRules.quiet(1, 5, 5));
        assertEquals("🔔 a", NotifyRules.digest(List.of("a")));
        assertTrue(NotifyRules.digest(List.of("y".repeat(1500), "z".repeat(1500))).length() <= 2000);
    }

    @Test
    void cardsRespectBothPrivacySettings() {
        assertTrue(CardRules.mayView(AccountStore.Privacy.DEFAULT, false, true));
        assertFalse(CardRules.mayView(AccountStore.Privacy.DEFAULT, false, false), "/profile hides the Minecraft name here");
        assertTrue(CardRules.mayView(AccountStore.Privacy.DEFAULT, true, false), "a card opened by name shows no link");
        assertFalse(CardRules.mayView(new AccountStore.Privacy(false, true, true), true, true));
    }

    @Test
    void remoteActionsKeepTheStaffHierarchy() {
        assertNull(RemoteCommand.refusal(RemoteCommand.Action.KICK, false, 0, -1));
        assertNotNull(RemoteCommand.refusal(RemoteCommand.Action.KICK, true, 0, 10));
        assertNotNull(RemoteCommand.refusal(RemoteCommand.Action.MUTE, false, 3, 3));
        assertNotNull(RemoteCommand.refusal(RemoteCommand.Action.MUTE, false, 1, -1), "an offline staff member can't act on staff");
        assertNull(RemoteCommand.refusal(RemoteCommand.Action.MUTE, false, 3, 4));
        assertNull(RemoteCommand.refusal(RemoteCommand.Action.MESSAGE, true, 9, -1), "a message is no punishment");
        assertNull(RemoteCommand.refusal(RemoteCommand.Action.UNFREEZE, true, 9, -1));
    }

    @Test
    void aConfirmationWorksOnceForItsOwnerAndExpires() {
        long[] now = {100};
        Confirmations<String> c = new Confirmations<>(() -> now[0]);
        String token = c.ask("me", "pay");
        assertNull(c.take("other", token), "someone else can't press it");
        assertEquals("pay", c.take("me", token));
        assertNull(c.take("me", token), "a double click pays once");
        String late = c.ask("me", "pay");
        now[0] += Confirmations.TTL_SECONDS + 1;
        assertNull(c.take("me", late));
        String old = c.ask("me", "first");
        String fresh = c.ask("me", "second");
        assertNull(c.take("me", old), "a new order replaces the old one");
        assertEquals("second", c.take("me", fresh));
    }

    @Test
    void feedLinesArePackedWithoutLosingAny() {
        assertEquals(List.of("a\nb", "cccc"), FeedsCommand.pack(List.of("a", "b", "cccc"), 5));
        assertEquals(List.of(), FeedsCommand.pack(List.of(), 5));
    }
}
