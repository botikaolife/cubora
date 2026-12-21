package com.mcserver.discordbot.game.log;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LogRulesTest {

    @Test
    void defaultKindsAreJoinQuitDeathAndNotCommands() {
        assertEquals(EnumSet.of(LogKind.JOIN, LogKind.QUIT, LogKind.DEATH), LogRules.defaultKinds());
        assertEquals(LogRules.defaultKinds(), LogRules.parseKinds(null).kinds(), "a missing list means the defaults");
    }

    @Test
    void anEmptyListIsKeptAndLogsNothing() {
        LogRules.Kinds k = LogRules.parseKinds(List.of());
        assertTrue(k.kinds().isEmpty());
        assertTrue(k.unknown().isEmpty());
    }

    @Test
    void kindWordsIgnoreCaseAndSpacesAndUnknownOnesAreReported() {
        LogRules.Kinds k = LogRules.parseKinds(Arrays.asList(" Join ", "COMMAND", "chat", "quit", null));
        assertEquals(EnumSet.of(LogKind.JOIN, LogKind.COMMAND, LogKind.QUIT), k.kinds());
        assertEquals(List.of("chat", "null"), k.unknown());
    }

    @Test
    void cleanDetailRemovesColourCodesWithTheirLetterAndControlCharacters() {
        assertEquals("red text", LogRules.cleanDetail("§cred§r text"));
        assertEquals("a b c", LogRules.cleanDetail("a\n\tb\u0007  c"));
        assertEquals("", LogRules.cleanDetail(null));
        assertEquals("", LogRules.cleanDetail("   "));
    }

    @Test
    void aLoneSectionSignIsRemoved() {
        assertEquals("az", LogRules.cleanDetail("a§§z"));
        assertEquals("x", LogRules.cleanDetail("x§"));
    }

    @Test
    void aLongDetailIsCutNotRefused() {
        String cut = LogRules.cleanDetail("x".repeat(500));
        assertEquals(LogRules.MAX_DETAIL, cut.length());
        assertTrue(cut.endsWith("..."));
        assertEquals("y".repeat(LogRules.MAX_DETAIL), LogRules.cleanDetail("y".repeat(LogRules.MAX_DETAIL)), "exactly the limit is kept whole");
    }

    @Test
    void privateCommandsLoseTheirArguments() {
        List<String> priv = LogRules.DEFAULT_PRIVATE_COMMANDS;
        assertEquals("/msg <hidden>", LogRules.commandDetail("/msg Alex meet me at the base", priv));
        assertEquals("/Minecraft:MSG <hidden>", LogRules.commandDetail("/Minecraft:MSG Alex hi", priv),
                "a namespace or capitals do not get around the list");
        assertEquals("/login <hidden>", LogRules.commandDetail("//login hunter2", priv));
        assertEquals("/me", LogRules.commandDetail("/me", priv), "a bare command has nothing to hide");
    }

    @Test
    void otherCommandsAreKeptWithOneLeadingSlash() {
        assertEquals("/home base", LogRules.commandDetail("home base", LogRules.DEFAULT_PRIVATE_COMMANDS));
        assertEquals("/home base", LogRules.commandDetail("///home   base", LogRules.DEFAULT_PRIVATE_COMMANDS));
        assertEquals("/tpa Steve", LogRules.commandDetail("/tpa Steve", List.of()));
        assertEquals("", LogRules.commandDetail("/", LogRules.DEFAULT_PRIVATE_COMMANDS));
        assertEquals("", LogRules.commandDetail(null, List.of()));
    }

    @Test
    void aCommandLineIsCutLikeAnyDetail() {
        String d = LogRules.commandDetail("/say " + "z".repeat(400), List.of());
        assertEquals(LogRules.MAX_DETAIL, d.length());
    }

    @Test
    void deathDetailFallsBackToDied() {
        assertEquals("Steve was slain by Zombie", LogRules.deathDetail("Steve was slain by Zombie"));
        assertEquals("died", LogRules.deathDetail(null));
        assertEquals("died", LogRules.deathDetail("  "));
    }

    @Test
    void onlyEnabledKindsAreRecorded() {
        assertTrue(LogRules.shouldRecord(LogKind.JOIN, EnumSet.of(LogKind.JOIN)));
        assertFalse(LogRules.shouldRecord(LogKind.COMMAND, LogRules.defaultKinds()));
        assertFalse(LogRules.shouldRecord(LogKind.JOIN, EnumSet.noneOf(LogKind.class)));
        assertFalse(LogRules.shouldRecord(null, LogRules.defaultKinds()));
        assertFalse(LogRules.shouldRecord(LogKind.JOIN, null));
    }

    @Test
    void retentionIsClampedAndTheCutoffFollowsIt() {
        assertEquals(1, LogRules.retentionDays(0));
        assertEquals(1, LogRules.retentionDays(-5));
        assertEquals(30, LogRules.retentionDays(30));
        assertEquals(3650, LogRules.retentionDays(99_999));
        assertEquals(3650, LogRules.retentionDays(3650));
        long now = 1_800_000_000L;
        assertEquals(now - 30 * 86_400L, LogRules.cutoff(now, 30));
        assertEquals(now - 86_400L, LogRules.cutoff(now, 0), "0 days is read as the minimum, not as keep nothing");
        assertEquals(0, LogRules.cutoff(100, 30), "a young clock never gives a negative cutoff");
    }

    @Test
    void pruneRunsSeveralTimesADayButNotEveryMinute() {
        assertTrue(LogRules.PRUNE_INTERVAL_HOURS >= 1 && LogRules.PRUNE_INTERVAL_HOURS <= 24, String.valueOf(LogRules.PRUNE_INTERVAL_HOURS));
    }
}
