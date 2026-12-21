package com.mcserver.discordbot.game.log;

import com.mcserver.discordbot.db.Database;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The activity table on real SQLite. */
class LogStoreTest {

    private Database db;
    private LogStore store;
    private final UUID steve = UUID.randomUUID();
    private final UUID alex = UUID.randomUUID();

    @BeforeEach
    void open() {
        db = Database.openInMemory();
        store = new LogStore(db);
    }

    @AfterEach
    void close() {
        db.close();
    }

    private LogEntry row(UUID who, String name, LogKind kind, String detail, long at) {
        return new LogEntry(0, kind, who, name, detail, null, 0, 0, 0, at);
    }

    @Test
    void addGivesAnIdAndRoundTripsEveryField() {
        LogEntry placed = store.add(new LogEntry(0, LogKind.DEATH, steve, "Steve", "Steve fell", "world_nether", -10, 64, 20, 1_000));
        LogEntry bare = store.add(row(steve, "Steve", LogKind.JOIN, "", 2_000));
        assertTrue(placed.id() > 0);
        assertTrue(bare.id() > placed.id());
        List<LogEntry> back = store.history(steve, 10);
        assertEquals(List.of(bare, placed), back, "everything comes back as stored, newest first");
        assertEquals("world_nether", back.get(1).world());
        assertEquals(-10, back.get(1).x());
        assertFalse(back.get(0).hasPlace(), "no world stays no world");
        assertEquals(0, back.get(0).y());
    }

    @Test
    void historyIsNewestFirstLimitedAndKeepsPlayersApart() {
        for (int i = 1; i <= 5; i++) store.add(row(steve, "Steve", LogKind.COMMAND, "/c" + i, 100L * i));
        store.add(row(alex, "Alex", LogKind.JOIN, "", 999));
        List<LogEntry> two = store.history(steve, 2);
        assertEquals(List.of("/c5", "/c4"), two.stream().map(LogEntry::detail).toList());
        assertEquals(5, store.count(steve));
        assertEquals(1, store.count(alex));
        assertEquals(6, store.countAll());
        assertEquals(List.of(), store.history(steve, 0));
        assertEquals(List.of(), store.history(UUID.randomUUID(), 5));
        assertEquals(0, store.count(UUID.randomUUID()));
    }

    @Test
    void rowsWithTheSameSecondKeepInsertionOrder() {
        store.add(row(steve, "Steve", LogKind.JOIN, "", 500));
        store.add(row(steve, "Steve", LogKind.DEATH, "died", 500));
        store.add(row(steve, "Steve", LogKind.QUIT, "", 500));
        assertEquals(List.of(LogKind.QUIT, LogKind.DEATH, LogKind.JOIN),
                store.history(steve, 10).stream().map(LogEntry::kind).toList());
    }

    @Test
    void historyOrderMatchesWhatLogViewExpects() {
        // A row stored late with an earlier time (clock moved back) sorts by time first, like LogView.history.
        store.add(row(steve, "Steve", LogKind.COMMAND, "/late-id-early-time", 100));
        store.add(row(steve, "Steve", LogKind.COMMAND, "/early-id-late-time", 900));
        store.add(row(steve, "Steve", LogKind.COMMAND, "/last", 100));
        List<LogEntry> rows = store.history(steve, 10);
        assertEquals(List.of("/early-id-late-time", "/last", "/late-id-early-time"), rows.stream().map(LogEntry::detail).toList());
        List<LogEntry> flipped = new java.util.ArrayList<>(rows);
        java.util.Collections.reverse(flipped);
        assertEquals(LogView.history("Steve", rows, 3, 1_000), LogView.history("Steve", flipped, 3, 1_000));
    }

    @Test
    void pruneRemovesOnlyRowsOlderThanTheCutoff() {
        store.add(row(steve, "Steve", LogKind.JOIN, "", 99));
        store.add(row(steve, "Steve", LogKind.JOIN, "", 100)); // exactly the cutoff stays
        store.add(row(alex, "Alex", LogKind.JOIN, "", 101));
        store.add(row(alex, "Alex", LogKind.JOIN, "", 5));
        assertEquals(2, store.prune(100));
        assertEquals(2, store.countAll());
        assertEquals(List.of(100L), store.history(steve, 10).stream().map(LogEntry::createdAt).toList());
        assertEquals(0, store.prune(100), "nothing left to remove");
        assertEquals(0, store.prune(0), "a cutoff of 0 removes nothing");
    }

    @Test
    void aLongTextAtTheLimitIsStored() {
        String text = "x".repeat(LogRules.MAX_DETAIL);
        store.add(row(steve, "Steve", LogKind.COMMAND, text, 1));
        assertEquals(text, store.history(steve, 1).get(0).detail());
    }

    @Test
    void textWithQuotesAndUnicodeIsKeptExactly() {
        String text = "/say it's \"fine\"; DROP TABLE mc_activity; -- é 日本";
        store.add(row(steve, "Stéve", LogKind.COMMAND, text, 1));
        LogEntry e = store.history(steve, 1).get(0);
        assertEquals(text, e.detail());
        assertEquals("Stéve", e.playerName());
        assertEquals(1, store.countAll());
    }
}
