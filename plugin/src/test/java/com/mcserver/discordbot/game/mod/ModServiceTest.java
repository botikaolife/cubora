package com.mcserver.discordbot.game.mod;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.mod.ModService.Who;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Mutes, warnings and freezes on real SQLite with a clock the test moves. */
class ModServiceTest {

    private static final long START = 1_800_000_000L;
    private final AtomicLong now = new AtomicLong(START);
    private Database db;
    private ModStore store;
    private ModService service;
    private final Who steve = Who.player(UUID.randomUUID(), "Steve");
    private final Who alex = Who.player(UUID.randomUUID(), "Alex");
    private final Who console = Who.console();

    @BeforeEach
    void open() {
        db = Database.openInMemory();
        store = new ModStore(db);
        service = new ModService(store, now::get);
    }

    @AfterEach
    void close() {
        db.close();
    }

    @Test
    void aMuteBlocksOnlyOnceTheTargetIsLoadedAndOnlyThatPlayer() {
        ModService.Issue issue = service.mute(steve, alex, false, 600, "spam");
        assertTrue(issue.ok());
        assertTrue(issue.punishment().id() > 0);
        assertEquals(Optional.empty(), service.activeMute(steve.uuid()), "not loaded reads as not muted");
        service.load(steve.uuid());
        assertEquals(Optional.of(issue.punishment()), service.activeMute(steve.uuid()));
        service.load(alex.uuid());
        assertEquals(Optional.empty(), service.activeMute(alex.uuid()));
    }

    @Test
    void aMuteIssuedWhileLoadedAppliesAtOnceAndEndsByTheClockWithoutAnyTimer() {
        service.load(steve.uuid());
        assertEquals(Optional.empty(), service.activeMute(steve.uuid()));
        service.mute(steve, alex, false, 600, "spam");
        assertTrue(service.activeMute(steve.uuid()).isPresent());
        now.set(START + 599);
        assertTrue(service.activeMute(steve.uuid()).isPresent());
        now.set(START + 600);
        assertEquals(Optional.empty(), service.activeMute(steve.uuid()), "ends exactly at its end time");
        assertEquals(1, service.history(steve.uuid()).size(), "an ended mute stays in the history");
    }

    @Test
    void loadingAfterARestartFindsStoredMutesAndSkipsEndedOnes() {
        service.mute(steve, alex, false, 60, "short");
        service.mute(steve, alex, false, PunishRules.PERMANENT, "long");
        now.set(START + 120);
        ModService fresh = new ModService(store, now::get); // a restarted server: empty cache, same database
        fresh.load(steve.uuid());
        Punishment m = fresh.activeMute(steve.uuid()).orElseThrow();
        assertEquals("long", m.reason());
        assertTrue(m.permanent());
    }

    @Test
    void overlappingMutesTheLongestCountsAndUnmuteLiftsAll() {
        service.load(steve.uuid());
        service.mute(steve, alex, false, 3_600, "first");
        service.mute(steve, alex, false, 600, "second, shorter");
        assertEquals("first", service.activeMute(steve.uuid()).orElseThrow().reason());
        now.set(START + 700);
        assertEquals("first", service.activeMute(steve.uuid()).orElseThrow().reason(), "the shorter one ended, the longer holds");
        List<Punishment> lifted = service.unmute(steve.uuid(), "Alex");
        assertEquals(1, lifted.size(), "only mutes still in force are lifted");
        assertEquals(Optional.empty(), service.activeMute(steve.uuid()));
        assertEquals(List.of(), service.unmute(steve.uuid(), "Alex"), "not muted any more");
        assertTrue(service.history(steve.uuid()).stream().filter(Punishment::revoked).count() == 1);
    }

    @Test
    void revokingOneOfTwoMutesLeavesTheOtherInForce() {
        service.load(steve.uuid());
        Punishment a = service.mute(steve, alex, false, PunishRules.PERMANENT, "a").punishment();
        Punishment b = service.mute(steve, alex, false, 3_600, "b").punishment();
        assertEquals(a.id(), service.activeMute(steve.uuid()).orElseThrow().id());
        assertTrue(service.revoke(a.id(), "Sam").isPresent());
        assertEquals(b.id(), service.activeMute(steve.uuid()).orElseThrow().id());
        assertEquals(Optional.empty(), service.revoke(a.id(), "Sam"), "second revoke does nothing");
        assertEquals("Sam", service.history(steve.uuid()).get(0).revokedBy());
        assertEquals(Optional.empty(), service.revoke(9_999, "Sam"));
    }

    @Test
    void warningsCountUntilRevokedAndNeverExpire() {
        service.load(steve.uuid());
        ModService.Issue one = service.warn(steve, alex, false, "rude");
        ModService.Issue two = service.warn(steve, console, false, "again");
        assertEquals(1, one.activeWarnings());
        assertEquals(2, two.activeWarnings());
        assertEquals(2, service.cachedWarnings(steve.uuid()));
        now.set(START + 365L * 86_400 * 5);
        assertEquals(2, service.cachedWarnings(steve.uuid()), "a warning never expires");
        assertTrue(service.revoke(one.punishment().id(), "Alex").isPresent());
        assertEquals(1, service.cachedWarnings(steve.uuid()));
        assertEquals(Optional.empty(), service.activeMute(steve.uuid()), "a warning does not mute");
    }

    @Test
    void youCannotPunishYourselfOrAnExemptPlayerAndNothingIsStored() {
        ModService.Issue self = service.mute(steve, steve, false, 600, "oops");
        assertFalse(self.ok());
        assertEquals(PunishRules.Denial.SELF, self.denial());
        assertEquals(null, self.punishment());
        ModService.Issue exempt = service.warn(steve, alex, true, "no");
        assertEquals(PunishRules.Denial.EXEMPT, exempt.denial());
        assertEquals(PunishRules.Denial.SELF, service.warn(steve, steve, true, "both").denial(), "self is reported first");
        assertEquals(List.of(), service.history(steve.uuid()));
    }

    @Test
    void theConsoleCanPunishAnyoneUnlessExemptAndIsStoredAsConsole() {
        ModService.Issue issue = service.warn(steve, console, false, "hello");
        assertTrue(issue.ok());
        assertEquals(null, issue.punishment().actor());
        assertEquals("console", issue.punishment().actorName());
        assertEquals(PunishRules.Denial.EXEMPT, service.mute(steve, console, true, 600, "x").denial());
    }

    @Test
    void badLengthOrReasonThrowsBeforeAnythingIsStored() {
        assertThrows(IllegalArgumentException.class, () -> service.mute(steve, alex, false, 59, "x"));
        assertThrows(IllegalArgumentException.class, () -> service.mute(steve, alex, false, PunishRules.MAX_MUTE_SECONDS + 1, "x"));
        assertThrows(IllegalArgumentException.class, () -> service.mute(steve, alex, false, 0, "x"));
        assertThrows(IllegalArgumentException.class, () -> service.mute(steve, alex, false, -2, "x"));
        assertThrows(IllegalArgumentException.class, () -> service.warn(steve, alex, false, "x".repeat(PunishRules.MAX_REASON + 1)));
        assertThrows(IllegalArgumentException.class, () -> service.unmute(steve.uuid(), " "));
        assertThrows(IllegalArgumentException.class, () -> service.revoke(1, ""));
        assertThrows(IllegalArgumentException.class, () -> service.mute(Who.console(), alex, false, 600, "x"));
        assertEquals(List.of(), service.history(steve.uuid()));
        // the limits themselves are allowed
        assertTrue(service.mute(steve, alex, false, PunishRules.MIN_MUTE_SECONDS, "x").ok());
        assertTrue(service.mute(steve, alex, false, PunishRules.MAX_MUTE_SECONDS, "x").ok());
        assertTrue(service.mute(steve, alex, false, PunishRules.PERMANENT, "x").ok());
    }

    @Test
    void theReasonIsCleanedTheWayTheCommandLayerCleansIt() {
        Punishment p = service.warn(steve, alex, false, "  §cbad   words\n here ").punishment();
        assertEquals("cbad words here", p.reason());
        assertEquals("No reason given", service.warn(steve, alex, false, "   ").punishment().reason());
    }

    @Test
    void joinNoticeNamesTheMuteAndTheWarningsAndIsEmptyWhenCleanOrNotLoaded() {
        service.mute(steve, alex, false, 3_600, "spam");
        service.warn(steve, alex, false, "rude");
        assertEquals(List.of(), service.joinNotice(steve.uuid()), "not loaded");
        service.load(steve.uuid());
        assertEquals(List.of("You are muted for another 1h. Reason: spam", "You have 1 warning on record."),
                service.joinNotice(steve.uuid()));
        service.load(alex.uuid());
        assertEquals(List.of(), service.joinNotice(alex.uuid()));
        now.set(START + 3_600);
        assertEquals(List.of("You have 1 warning on record."), service.joinNotice(steve.uuid()));
    }

    @Test
    void unloadForgetsTheCacheButNotTheDatabase() {
        service.load(steve.uuid());
        service.mute(steve, alex, false, 600, "spam");
        service.unload(steve.uuid());
        assertFalse(service.loaded(steve.uuid()));
        assertEquals(Optional.empty(), service.activeMute(steve.uuid()));
        service.mute(steve, alex, false, 600, "again"); // not loaded: stored, cache stays empty
        assertFalse(service.loaded(steve.uuid()));
        service.load(steve.uuid());
        assertEquals("again", service.activeMute(steve.uuid()).orElseThrow().reason());
        assertEquals(2, service.history(steve.uuid()).size());
    }

    @Test
    void freezeIsMemoryOnlySurvivesLeavingAndEndsOnUnfreezeOrShutdown() {
        UUID a = steve.uuid();
        UUID b = alex.uuid();
        assertTrue(service.freeze(a));
        assertFalse(service.freeze(a), "already frozen");
        service.load(a);
        service.unload(a); // leaving the server
        assertTrue(service.isFrozen(a), "logging out does not end a freeze");
        assertFalse(service.isFrozen(b));
        assertTrue(service.freeze(b));
        assertEquals(Set.of(a, b), service.frozenPlayers());
        assertTrue(service.unfreeze(a));
        assertFalse(service.unfreeze(a), "was not frozen");
        service.shutdown();
        assertFalse(service.isFrozen(b));
        assertEquals(Set.of(), service.frozenPlayers());
        assertEquals(List.of(), db.query("SELECT 1 FROM mc_punishments", r -> 1), "a freeze is never stored");
    }

    @Test
    void shutdownClearsTheCacheButStoredMutesLoadAgain() {
        service.load(steve.uuid());
        service.mute(steve, alex, false, 600, "spam");
        service.shutdown();
        assertEquals(Optional.empty(), service.activeMute(steve.uuid()));
        service.load(steve.uuid());
        assertTrue(service.activeMute(steve.uuid()).isPresent());
    }

    @Test
    void aStaffFreezeRefusesYourselfAndAnExemptPlayerAndSaysWhenAlreadyFrozen() {
        ModService.Freeze self = service.freeze(steve, steve, false);
        assertFalse(self.ok());
        assertEquals(PunishRules.Denial.SELF, self.denial());
        assertFalse(service.isFrozen(steve.uuid()), "a refused freeze changes nothing");

        ModService.Freeze exempt = service.freeze(steve, alex, true);
        assertEquals(PunishRules.Denial.EXEMPT, exempt.denial());
        assertFalse(service.isFrozen(steve.uuid()));

        ModService.Freeze first = service.freeze(steve, alex, false);
        assertTrue(first.ok());
        assertTrue(first.changed());
        assertTrue(service.isFrozen(steve.uuid()));

        ModService.Freeze again = service.freeze(steve, console, false);
        assertTrue(again.ok());
        assertFalse(again.changed(), "already frozen");

        assertTrue(service.freeze(alex, console, false).changed(), "the console may freeze anyone who is not exempt");
        assertEquals(Set.of(steve.uuid(), alex.uuid()), service.frozenPlayers());
        assertTrue(store.history(steve.uuid()).isEmpty(), "a freeze is never stored");
    }
}
