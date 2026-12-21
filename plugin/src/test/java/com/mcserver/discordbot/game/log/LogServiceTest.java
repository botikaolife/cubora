package com.mcserver.discordbot.game.log;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.log.LogService.Place;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Recording, settings, history and pruning on real SQLite with a clock the test moves. */
class LogServiceTest {

    private static final long START = 1_800_000_000L;
    private final AtomicLong now = new AtomicLong(START);
    private Database db;
    private LogStore store;
    private LogService service;
    private final UUID steve = UUID.randomUUID();
    private final Place spawn = new Place("world", 10, 64, -20);

    @BeforeEach
    void open() {
        db = Database.openInMemory();
        store = new LogStore(db);
        service = new LogService(store, now::get);
    }

    @AfterEach
    void close() {
        db.close();
    }

    @Test
    void theDefaultsLogJoinQuitAndDeathButNotCommands() {
        assertEquals(EnumSet.of(LogKind.JOIN, LogKind.QUIT, LogKind.DEATH), service.settings().kinds());
        assertEquals(30, service.settings().retentionDays());
        assertEquals(LogRules.DEFAULT_PRIVATE_COMMANDS, service.settings().privateCommands());
        assertTrue(service.recordJoin(steve, "Steve", spawn).isPresent());
        assertTrue(service.recordQuit(steve, "Steve", spawn).isPresent());
        assertTrue(service.recordDeath(steve, "Steve", "Steve fell", spawn).isPresent());
        assertEquals(Optional.empty(), service.recordCommand(steve, "Steve", "/home", spawn));
        assertEquals(3, store.count(steve), "the command was not written");
    }

    @Test
    void aRowCarriesTheClockAndThePlace() {
        now.set(START + 7);
        LogEntry e = service.recordJoin(steve, "Steve", spawn).orElseThrow();
        assertEquals(START + 7, e.createdAt());
        assertEquals(LogKind.JOIN, e.kind());
        assertEquals("", e.detail());
        assertEquals("world", e.world());
        assertEquals(-20, e.z());
        assertTrue(e.id() > 0);
        LogEntry noPlace = service.recordQuit(steve, "Steve", null).orElseThrow();
        assertFalse(noPlace.hasPlace());
        assertEquals(List.of(noPlace.id(), e.id()), store.history(steve, 5).stream().map(LogEntry::id).toList());
    }

    @Test
    void aDeathUsesTheCleanedMessageOrSaysDied() {
        assertEquals("Steve fell from a high place", service.recordDeath(steve, "Steve", "§cSteve fell\nfrom a high place", spawn).orElseThrow().detail());
        assertEquals("died", service.recordDeath(steve, "Steve", null, spawn).orElseThrow().detail());
        assertEquals("died", service.recordDeath(steve, "Steve", "   ", spawn).orElseThrow().detail());
        String longText = "x".repeat(500);
        String stored = service.recordDeath(steve, "Steve", longText, spawn).orElseThrow().detail();
        assertEquals(LogRules.MAX_DETAIL, stored.length(), "cut, never refused");
        assertTrue(stored.endsWith("..."));
    }

    @Test
    void configureTurnsKindsOnAndOffAndReportsUnknownWords() {
        List<String> unknown = service.configure(List.of("command", "JOIN ", "chat", "teleport"), null, 30);
        assertEquals(List.of("chat", "teleport"), unknown);
        assertEquals(EnumSet.of(LogKind.COMMAND, LogKind.JOIN), service.settings().kinds());
        assertTrue(service.recordCommand(steve, "Steve", "/home base", spawn).isPresent());
        assertEquals(Optional.empty(), service.recordQuit(steve, "Steve", spawn), "quit is now off");
        assertEquals(Optional.empty(), service.recordDeath(steve, "Steve", "died", spawn));
        assertFalse(service.enabled(LogKind.QUIT));
        assertTrue(service.enabled(LogKind.COMMAND));
    }

    @Test
    void anEmptyKindListLogsNothingAndAMissingOneMeansTheDefaults() {
        service.configure(List.of(), null, 30);
        assertEquals(Optional.empty(), service.recordJoin(steve, "Steve", spawn));
        assertEquals(0, store.countAll());
        service.configure(null, null, 30);
        assertTrue(service.recordJoin(steve, "Steve", spawn).isPresent());
        assertEquals(LogRules.defaultKinds(), service.settings().kinds());
    }

    @Test
    void privateCommandsKeepNoArgumentsAndAnEmptyListHidesNothing() {
        service.configure(List.of("command"), null, 30);
        assertEquals("/msg <hidden>", service.recordCommand(steve, "Steve", "/msg Alex my secret", spawn).orElseThrow().detail());
        assertEquals("/Minecraft:Login <hidden>", service.recordCommand(steve, "Steve", "/Minecraft:Login hunter2", spawn).orElseThrow().detail());
        assertEquals("/home base", service.recordCommand(steve, "Steve", "/home base", spawn).orElseThrow().detail());
        service.configure(List.of("command"), List.of("secret"), 30);
        assertEquals("/secret <hidden>", service.recordCommand(steve, "Steve", "/secret x", spawn).orElseThrow().detail());
        assertEquals("/msg Alex hi", service.recordCommand(steve, "Steve", "/msg Alex hi", spawn).orElseThrow().detail(), "a custom list replaces the default list");
        service.configure(List.of("command"), List.of(), 30);
        assertEquals("/login hunter2", service.recordCommand(steve, "Steve", "/login hunter2", spawn).orElseThrow().detail(), "empty list: nothing is hidden");
        assertEquals(List.of("hunter2"), List.of(store.history(steve, 1).get(0).detail().split(" ")[1]));
    }

    @Test
    void aBlankCommandLineWritesNothing() {
        service.configure(List.of("command"), null, 30);
        assertEquals(Optional.empty(), service.recordCommand(steve, "Steve", "", spawn));
        assertEquals(Optional.empty(), service.recordCommand(steve, "Steve", "/", spawn));
        assertEquals(Optional.empty(), service.recordCommand(steve, "Steve", null, spawn));
        assertEquals(0, store.countAll());
    }

    @Test
    void aRowThatTheModelRefusesIsRefusedNotStored() {
        assertThrows(IllegalArgumentException.class, () -> service.recordJoin(steve, "  ", spawn));
        assertThrows(IllegalArgumentException.class, () -> new Place(" ", 1, 2, 3));
        assertEquals(0, store.countAll());
    }

    @Test
    void historyIsTheNewestFifteenAndTheTotal() {
        for (int i = 1; i <= 20; i++) {
            now.set(START + i);
            service.recordDeath(steve, "Steve", "death " + i, spawn);
        }
        service.recordJoin(UUID.randomUUID(), "Alex", spawn);
        LogService.History h = service.history(steve);
        assertEquals(LogView.ROWS, h.newest().size());
        assertEquals(20, h.total());
        assertEquals("death 20", h.newest().get(0).detail());
        assertEquals("death 6", h.newest().get(14).detail());
        List<String> lines = LogView.history("Steve", h.newest(), h.total(), now.get());
        assertEquals("... and 5 more", lines.get(lines.size() - 1));
        assertEquals(List.of(LogView.empty("Zed")), LogView.history("Zed", service.history(UUID.randomUUID()).newest(), 0, now.get()));
    }

    @Test
    void pruneUsesTheRetentionAndKeepsTheBoundary() {
        long day = 86_400L;
        service.configure(null, null, 7);
        now.set(START - 8 * day);
        service.recordJoin(steve, "Steve", spawn); // 8 days old: goes
        now.set(START - 7 * day);
        service.recordQuit(steve, "Steve", spawn); // exactly 7 days old: stays
        now.set(START - day);
        service.recordJoin(steve, "Steve", spawn);
        now.set(START);
        assertEquals(1, service.prune());
        assertEquals(2, store.count(steve));
        assertEquals(0, service.prune(), "running it again removes nothing");
    }

    @Test
    void retentionIsClampedAndAShorterOneAppliesAtOnce() {
        service.configure(null, null, 0);
        assertEquals(1, service.settings().retentionDays(), "0 reads as 1 day, never keep-nothing");
        service.configure(null, null, -5);
        assertEquals(1, service.settings().retentionDays());
        service.configure(null, null, 99_999);
        assertEquals(3650, service.settings().retentionDays());
        long day = 86_400L;
        now.set(START - 3 * day);
        service.recordJoin(steve, "Steve", spawn);
        now.set(START);
        service.configure(null, null, 365);
        assertEquals(0, service.prune());
        service.configure(null, null, 2);
        assertEquals(1, service.prune(), "a reload with fewer days prunes more");
    }

    @Test
    void aClockAtZeroNeverWritesANegativeTime() {
        now.set(-50);
        assertEquals(0, service.recordJoin(steve, "Steve", spawn).orElseThrow().createdAt());
        assertEquals(0, service.prune());
    }

    @Test
    void theSettingsObjectCannotBeChangedFromOutside() {
        List<String> kinds = new java.util.ArrayList<>(List.of("join"));
        service.configure(kinds, null, 30);
        kinds.add("command");
        assertFalse(service.enabled(LogKind.COMMAND), "a list edited after configure changes nothing");
        assertThrows(UnsupportedOperationException.class, () -> service.settings().kinds().add(LogKind.COMMAND));
    }
}
