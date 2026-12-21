package com.mcserver.discordbot.game.mod;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The decisions behind {@link ModListener}: command matching, freeze movement and notice throttling. */
class ModRulesTest {

    @Test
    void commandLabelIgnoresSlashCaseArgumentsAndNamespace() {
        assertEquals("msg", ModRules.commandLabel("/msg Alex hi"));
        assertEquals("msg", ModRules.commandLabel("/MSG Alex hi"));
        assertEquals("msg", ModRules.commandLabel("/minecraft:msg Alex hi"));
        assertEquals("msg", ModRules.commandLabel("  //  msg Alex"));
        assertEquals("me", ModRules.commandLabel("/me waves"));
        assertEquals("home", ModRules.commandLabel("home"));
    }

    @Test
    void commandLabelIsEmptyWhenThereIsNoCommandName() {
        assertEquals("", ModRules.commandLabel(null));
        assertEquals("", ModRules.commandLabel(""));
        assertEquals("", ModRules.commandLabel("/"));
        assertEquals("", ModRules.commandLabel("   "));
        assertEquals("", ModRules.commandLabel("/minecraft:"));
    }

    @Test
    void normalizeCleansAConfiguredList() {
        assertEquals(Set.of("msg", "tell", "me"), ModRules.normalize(List.of("/MSG", " tell ", "minecraft:me", "", "  ", "/")));
        assertEquals(Set.of(), ModRules.normalize(null));
        assertEquals(Set.of(), ModRules.normalize(List.of()));
    }

    @Test
    void mutedPlayerCannotUseListedMessageCommandsInAnySpelling() {
        List<String> blocked = ModRules.DEFAULT_MUTED_BLOCKED;
        assertTrue(ModRules.mutedBlocks("/msg Alex hi", blocked));
        assertTrue(ModRules.mutedBlocks("/Tell Alex hi", blocked));
        assertTrue(ModRules.mutedBlocks("/minecraft:w Alex hi", blocked));
        assertTrue(ModRules.mutedBlocks("/me waves", blocked));
        assertFalse(ModRules.mutedBlocks("/home", blocked), "not a message command");
        assertFalse(ModRules.mutedBlocks("/messages", blocked), "a longer name is a different command");
        assertFalse(ModRules.mutedBlocks("/", blocked));
    }

    @Test
    void anEmptyBlockedListBlocksNothing() {
        assertFalse(ModRules.mutedBlocks("/msg Alex hi", List.of()));
        assertFalse(ModRules.mutedBlocks("/msg Alex hi", null));
    }

    @Test
    void frozenPlayerMayOnlyUseAllowedCommands() {
        List<String> allowed = ModRules.DEFAULT_FROZEN_ALLOWED;
        assertFalse(ModRules.frozenBlocks("/help", allowed));
        assertFalse(ModRules.frozenBlocks("/HELP 2", allowed));
        assertFalse(ModRules.frozenBlocks("/minecord:help", allowed));
        assertTrue(ModRules.frozenBlocks("/home", allowed));
        assertTrue(ModRules.frozenBlocks("/tpa Alex", allowed));
        assertTrue(ModRules.frozenBlocks("/spawn", allowed));
        assertTrue(ModRules.frozenBlocks("/helpme", allowed), "a longer name is a different command");
    }

    @Test
    void frozenWithAnEmptyAllowListRefusesEveryCommandButNotNonCommands() {
        assertTrue(ModRules.frozenBlocks("/help", List.of()));
        assertTrue(ModRules.frozenBlocks("/help", null));
        assertFalse(ModRules.frozenBlocks("/", List.of()), "no command name, nothing to refuse");
        assertFalse(ModRules.frozenBlocks("", List.of()));
    }

    @Test
    void shippedDefaultsAreUsableLists() {
        assertEquals(ModRules.DEFAULT_MUTED_BLOCKED.size(), ModRules.normalize(ModRules.DEFAULT_MUTED_BLOCKED).size(),
                "no duplicates or blanks in the default muted list");
        assertTrue(ModRules.DEFAULT_MUTED_BLOCKED.containsAll(List.of("msg", "tell", "w", "me")));
        assertEquals(List.of("help"), ModRules.DEFAULT_FROZEN_ALLOWED);
    }

    @Test
    void freezeAllowsMovingInsideTheBlockAndTurning() {
        assertFalse(ModRules.freezeBlocksMove(10.2, 64, 5.2, 10.7, 64, 5.9));
        assertFalse(ModRules.freezeBlocksMove(10.2, 64, 5.2, 10.2, 64, 5.2), "head turn only");
        assertFalse(ModRules.freezeBlocksMove(-0.2, 64, -0.2, -0.9, 64, -0.9), "same block on the negative side");
    }

    @Test
    void freezeStopsLeavingTheBlockColumn() {
        assertTrue(ModRules.freezeBlocksMove(10.9, 64, 5.5, 11.1, 64, 5.5));
        assertTrue(ModRules.freezeBlocksMove(10.5, 64, 5.9, 10.5, 64, 6.1));
        assertTrue(ModRules.freezeBlocksMove(0.1, 64, 0.5, -0.1, 64, 0.5), "crossing zero is a different block");
    }

    @Test
    void freezeStopsGoingUpButLetsAPlayerFall() {
        assertTrue(ModRules.freezeBlocksMove(10.5, 64.0, 5.5, 10.5, 64.42, 5.5), "a jump");
        assertFalse(ModRules.freezeBlocksMove(10.5, 70.0, 5.5, 10.5, 69.2, 5.5), "falling");
        assertFalse(ModRules.freezeBlocksMove(10.5, 64.0, 5.5, 10.5, 64.0, 5.5));
    }

    @Test
    void throttleAllowsTheFirstNoticeThenWaitsForTheGap() {
        ModRules.Throttle t = new ModRules.Throttle(3_000);
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        assertTrue(t.ready(a, 1_000));
        assertFalse(t.ready(a, 2_000));
        assertFalse(t.ready(a, 3_999));
        assertTrue(t.ready(a, 4_000), "exactly the gap later");
        assertTrue(t.ready(b, 2_000), "another player has their own clock");
    }

    @Test
    void throttleForgetAndClearStartOver() {
        ModRules.Throttle t = new ModRules.Throttle(3_000);
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        assertTrue(t.ready(a, 1_000));
        assertTrue(t.ready(b, 1_000));
        t.forget(a);
        assertTrue(t.ready(a, 1_500));
        assertFalse(t.ready(b, 1_500));
        t.clear();
        assertTrue(t.ready(b, 1_600));
    }

    @Test
    void throttleTreatsAClockThatWentBackwardsAsReady() {
        ModRules.Throttle t = new ModRules.Throttle(3_000);
        UUID a = UUID.randomUUID();
        assertTrue(t.ready(a, 10_000));
        assertTrue(t.ready(a, 5_000), "an earlier timestamp must not lock the player out");
    }
}
