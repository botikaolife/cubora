package com.mcserver.discordbot.game.log;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LogViewTest {

    private static final long NOW = 1_800_000_000L;
    private final UUID steve = UUID.randomUUID();

    private LogEntry entry(long id, LogKind kind, String detail, String world, long createdAt) {
        return new LogEntry(id, kind, steve, "Steve", detail, world, 10, 64, -20, createdAt);
    }

    @Test
    void agoReadsJustNowUnderAMinuteAndIsSafeForTheFuture() {
        assertEquals("just now", LogView.ago(NOW - 59, NOW));
        assertEquals("1m", LogView.ago(NOW - 60, NOW).replace(" ago", ""));
        assertEquals("2h 5m ago", LogView.ago(NOW - 7_500, NOW));
        assertEquals("just now", LogView.ago(NOW + 500, NOW));
    }

    @Test
    void eachKindHasItsOwnLine() {
        assertEquals("[2h 5m ago] Steve joined (world 10 64 -20)", LogView.line(entry(1, LogKind.JOIN, "", "world", NOW - 7_500), NOW));
        assertEquals("[just now] Steve left", LogView.line(entry(2, LogKind.QUIT, "", null, NOW), NOW));
        assertEquals("[just now] Steve was slain by Zombie (world_nether 10 64 -20)",
                LogView.line(entry(3, LogKind.DEATH, "Steve was slain by Zombie", "world_nether", NOW), NOW));
        assertEquals("[just now] Steve died", LogView.line(entry(4, LogKind.DEATH, "", null, NOW), NOW));
        assertEquals("[just now] Steve ran /home base", LogView.line(entry(5, LogKind.COMMAND, "/home base", null, NOW), NOW));
        assertEquals("[just now] Steve ran a command", LogView.line(entry(6, LogKind.COMMAND, "", null, NOW), NOW));
    }

    @Test
    void emptyHistoryIsOneLine() {
        assertEquals(List.of("No activity on record for Steve."), LogView.history("Steve", List.of(), 0, NOW));
    }

    @Test
    void historyIsNewestFirstEvenForUnsortedInput() {
        List<LogEntry> rows = new ArrayList<>(List.of(
                entry(1, LogKind.JOIN, "", null, NOW - 300),
                entry(3, LogKind.QUIT, "", null, NOW - 100),
                entry(2, LogKind.DEATH, "Steve fell", null, NOW - 200)));
        List<String> lines = LogView.history("Steve", rows, 3, NOW);
        assertEquals("Activity for Steve (newest first):", lines.get(0));
        assertTrue(lines.get(1).contains("left"));
        assertTrue(lines.get(2).contains("fell"));
        assertTrue(lines.get(3).contains("joined"));
        assertEquals(4, lines.size());
    }

    @Test
    void sameSecondRowsFallBackToTheHigherIdFirst() {
        List<LogEntry> rows = new ArrayList<>(List.of(
                entry(1, LogKind.JOIN, "", null, NOW - 10),
                entry(2, LogKind.QUIT, "", null, NOW - 10)));
        Collections.shuffle(rows);
        List<String> lines = LogView.history("Steve", rows, 2, NOW);
        assertTrue(lines.get(1).contains("left"));
    }

    @Test
    void historyShowsFifteenRowsAndCountsTheRest() {
        List<LogEntry> rows = new ArrayList<>();
        for (int i = 1; i <= 20; i++) rows.add(entry(i, LogKind.JOIN, "", null, NOW - 1_000 + i));
        List<String> lines = LogView.history("Steve", rows, 40, NOW);
        assertEquals(1 + LogView.ROWS + 1, lines.size());
        assertEquals("... and 25 more", lines.get(lines.size() - 1), "total 40 minus the 15 shown");
        List<String> exact = LogView.history("Steve", rows.subList(0, 15), 15, NOW);
        assertEquals(1 + 15, exact.size(), "no 'more' line when everything is shown");
    }

    @Test
    void kindsLineNamesWhatIsLoggedInOrder() {
        assertEquals("Logging: join, quit, death. Kept for 30 days.", LogView.kindsLine(LogRules.defaultKinds(), 30));
        assertEquals("Logging: nothing. Kept for 1 day.", LogView.kindsLine(EnumSet.noneOf(LogKind.class), 1));
        assertEquals("Logging: join, command. Kept for 7 days.", LogView.kindsLine(EnumSet.of(LogKind.COMMAND, LogKind.JOIN), 7));
    }

    @Test
    void aRowCannotBeBuiltWrong() {
        assertThrows(IllegalArgumentException.class, () -> new LogEntry(0, LogKind.JOIN, steve, " ", "", null, 0, 0, 0, NOW));
        assertThrows(IllegalArgumentException.class, () -> new LogEntry(0, LogKind.JOIN, steve, "Steve", "x".repeat(201), null, 0, 0, 0, NOW));
        assertThrows(IllegalArgumentException.class, () -> new LogEntry(0, LogKind.JOIN, steve, "Steve", "", " ", 0, 0, 0, NOW));
        assertThrows(IllegalArgumentException.class, () -> new LogEntry(0, LogKind.JOIN, steve, "Steve", "", null, 0, 0, 0, -1));
        assertThrows(NullPointerException.class, () -> new LogEntry(0, LogKind.JOIN, steve, "Steve", null, null, 0, 0, 0, NOW));
    }

    @Test
    void kindWordsRoundTrip() {
        for (LogKind kind : LogKind.values()) {
            assertEquals(kind, LogKind.byLabel(kind.label()).orElseThrow());
            assertEquals(kind.label(), LogRules.kindWord(kind));
        }
        assertTrue(LogKind.byLabel("chat").isEmpty());
        assertTrue(LogKind.byLabel(null).isEmpty());
    }

    @Test
    void aDeathStoredAsDiedStillNamesThePlayer() {
        // LogService stores "died" (LogRules.DIED) when the server gave no death message; the row must still say who.
        assertEquals("[just now] Steve died (world 10 64 -20)", LogView.line(entry(5, LogKind.DEATH, LogRules.DIED, "world", NOW), NOW));
        assertEquals("[just now] Steve died", LogView.line(entry(6, LogKind.DEATH, LogRules.DIED, null, NOW), NOW));
        assertEquals(LogRules.DIED, LogRules.deathDetail(null), "the constant is what a missing message stores");
        // a real message that merely contains the word is shown as written
        assertEquals("[just now] Steve died of dysentery", LogView.line(entry(7, LogKind.DEATH, "Steve died of dysentery", null, NOW), NOW));
    }

    @Test
    void theUnknownKindWarningNamesTheWordAndEveryValidKind() {
        String text = LogView.unknownKindWarning("comand");
        assertTrue(text.contains("\"comand\""), text);
        for (LogKind kind : LogKind.values()) assertTrue(text.contains(kind.label()), text);
        assertTrue(text.startsWith("gameplay.activity.kinds"), text);
    }
}
