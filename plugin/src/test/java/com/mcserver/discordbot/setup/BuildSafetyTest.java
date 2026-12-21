package com.mcserver.discordbot.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/** Session 10B1: failure sorting, the build's time and failure budget, the item report, and one build per server. */
class BuildSafetyTest {

    private static final long MINUTE = 60_000_000_000L;
    private static final long SECOND = 1_000_000_000L;

    private static BuildControl control(AtomicLong clock) {
        return new BuildControl(clock::get, Duration.ofMinutes(10), 3, Duration.ofSeconds(5));
    }

    // --- FailureKind ---------------------------------------------------------------------------

    @Test
    void discordCodesAreSorted() {
        assertEquals(FailureKind.PERMISSION, FailureKind.classify(50013));
        assertEquals(FailureKind.NO_ACCESS, FailureKind.classify(50001));
        assertEquals(FailureKind.ROLE_LIMIT, FailureKind.classify(30005));
        assertEquals(FailureKind.CHANNEL_LIMIT, FailureKind.classify(30013));
        assertEquals(FailureKind.GONE, FailureKind.classify(10003));
        assertEquals(FailureKind.GONE, FailureKind.classify(10011));
        assertEquals(FailureKind.OTHER, FailureKind.classify(0));
        assertEquals(FailureKind.OTHER, FailureKind.classify(12345));
    }

    @Test
    void onlyTheLimitsBlockAKindOfItem() {
        for (FailureKind kind : FailureKind.values()) {
            assertFalse(kind.hint().isBlank());
            assertEquals(kind == FailureKind.ROLE_LIMIT, kind.blocksRoles());
            assertEquals(kind == FailureKind.CHANNEL_LIMIT, kind.blocksChannels());
        }
    }

    // --- BuildControl --------------------------------------------------------------------------

    @Test
    void aFreshBuildMayCallDiscord() {
        BuildControl c = control(new AtomicLong());
        for (SetupPlanner.Type type : SetupPlanner.Type.values()) assertNull(c.blockReason(type));
        assertFalse(c.stopped());
    }

    @Test
    void theTimeBudgetStopsTheBuildAtTenMinutes() {
        AtomicLong clock = new AtomicLong(5 * SECOND);
        BuildControl c = control(clock);
        clock.set(5 * SECOND + 10 * MINUTE - 1);
        assertNull(c.blockReason(SetupPlanner.Type.TEXT));
        clock.set(5 * SECOND + 10 * MINUTE);
        String reason = c.blockReason(SetupPlanner.Type.TEXT);
        assertNotNull(reason);
        assertTrue(reason.contains("10 minutes"));
        assertTrue(c.stopped());
        assertNotNull(c.blockReason(SetupPlanner.Type.ROLE));
    }

    @Test
    void threeFailuresInARowStopTheBuild() {
        BuildControl c = control(new AtomicLong());
        c.failed(FailureKind.PERMISSION);
        c.failed(FailureKind.OTHER);
        assertNull(c.blockReason(SetupPlanner.Type.TEXT));
        c.failed(FailureKind.PERMISSION);
        String reason = c.blockReason(SetupPlanner.Type.TEXT);
        assertNotNull(reason);
        assertTrue(reason.contains("3 failed requests in a row"));
        assertTrue(reason.contains(FailureKind.PERMISSION.hint()));
        assertNotNull(c.blockReason(SetupPlanner.Type.ROLE));
    }

    @Test
    void aSuccessStartsTheCountAgain() {
        BuildControl c = control(new AtomicLong());
        c.failed(FailureKind.OTHER);
        c.failed(FailureKind.OTHER);
        c.succeeded();
        c.failed(FailureKind.OTHER);
        c.failed(FailureKind.OTHER);
        assertNull(c.blockReason(SetupPlanner.Type.TEXT));
        assertFalse(c.stopped());
    }

    @Test
    void aChannelLimitBlocksChannelsAndNotRoles() {
        BuildControl c = control(new AtomicLong());
        c.failed(FailureKind.CHANNEL_LIMIT);
        assertNotNull(c.blockReason(SetupPlanner.Type.TEXT));
        assertNotNull(c.blockReason(SetupPlanner.Type.VOICE));
        assertNotNull(c.blockReason(SetupPlanner.Type.CATEGORY));
        assertNull(c.blockReason(SetupPlanner.Type.ROLE));
        assertFalse(c.stopped());
    }

    @Test
    void aRoleLimitBlocksRolesAndNotChannels() {
        BuildControl c = control(new AtomicLong());
        c.failed(FailureKind.ROLE_LIMIT);
        assertNotNull(c.blockReason(SetupPlanner.Type.ROLE));
        assertNull(c.blockReason(SetupPlanner.Type.TEXT));
        assertFalse(c.stopped());
    }

    @Test
    void limitsDoNotCountAsFailuresInARow() {
        BuildControl c = control(new AtomicLong());
        c.failed(FailureKind.CHANNEL_LIMIT);
        c.failed(FailureKind.CHANNEL_LIMIT);
        c.failed(FailureKind.CHANNEL_LIMIT);
        c.failed(FailureKind.ROLE_LIMIT);
        assertFalse(c.stopped());
    }

    @Test
    void repeatedRoleLimitsDoNotCountAsFailuresInARowEither() {
        BuildControl c = control(new AtomicLong());
        c.failed(FailureKind.ROLE_LIMIT);
        c.failed(FailureKind.ROLE_LIMIT);
        c.failed(FailureKind.ROLE_LIMIT);
        assertFalse(c.stopped());
        assertNull(c.blockReason(SetupPlanner.Type.TEXT));
    }

    @Test
    void progressIsDueOncePerInterval() {
        AtomicLong clock = new AtomicLong();
        BuildControl c = control(clock);
        assertFalse(c.progressDue());
        clock.set(4 * SECOND);
        assertFalse(c.progressDue());
        clock.set(5 * SECOND);
        assertTrue(c.progressDue());
        assertFalse(c.progressDue());
        clock.set(9 * SECOND);
        assertFalse(c.progressDue());
        clock.set(10 * SECOND);
        assertTrue(c.progressDue());
    }

    @Test
    void theBudgetMustLeaveRoomToShowTheSummary() {
        AtomicLong clock = new AtomicLong();
        assertThrows(IllegalArgumentException.class, () -> new BuildControl(clock::get, Duration.ofMinutes(15), 3, Duration.ofSeconds(5)));
        assertThrows(IllegalArgumentException.class, () -> new BuildControl(clock::get, Duration.ofMinutes(20), 3, Duration.ofSeconds(5)));
        assertThrows(IllegalArgumentException.class, () -> new BuildControl(clock::get, Duration.ZERO, 3, Duration.ofSeconds(5)));
        assertThrows(IllegalArgumentException.class, () -> new BuildControl(clock::get, Duration.ofMinutes(1), 0, Duration.ofSeconds(5)));
        assertTrue(BuildControl.DEFAULT_BUDGET.compareTo(BuildControl.HOOK_LIFETIME) < 0);
    }

    @Test
    void theStandardControlIsUsable() {
        BuildControl c = BuildControl.standard();
        assertNull(c.blockReason(SetupPlanner.Type.ROLE));
    }

    @Test
    void theProgressLineNeverShowsMoreThanTheTotal() {
        assertEquals("Working: 3 of 10 done", BuildControl.progressLine(3, 10));
        assertEquals("Working: 10 of 10 done", BuildControl.progressLine(12, 10));
    }

    // --- BuildReport ---------------------------------------------------------------------------

    @Test
    void labelsMatchTheSummaryWording() {
        assertEquals("Role Staff", BuildReport.label(SetupPlanner.Type.ROLE, "Staff"));
        assertEquals("Category Info", BuildReport.label(SetupPlanner.Type.CATEGORY, "Info"));
        assertEquals("Voice Lounge", BuildReport.label(SetupPlanner.Type.VOICE, "Lounge"));
        assertEquals("#rules", BuildReport.label(SetupPlanner.Type.TEXT, "rules"));
    }

    @Test
    void aFailureIsListedWithItsHintAndDiscordsWording() {
        BuildReport report = new BuildReport();
        report.failed("#rules", FailureKind.PERMISSION, "50013: Missing Permissions");
        report.failed("#news", FailureKind.OTHER, null);
        report.failed("#faq", FailureKind.OTHER, "  ");
        assertEquals("#rules: " + FailureKind.PERMISSION.hint() + " (50013: Missing Permissions)", report.failed().get(0));
        assertEquals("#news: " + FailureKind.OTHER.hint(), report.failed().get(1));
        assertEquals("#faq: " + FailureKind.OTHER.hint(), report.failed().get(2));
    }

    @Test
    void everyChannelOfAFailedCategoryIsListed() {
        BuildReport report = new BuildReport();
        report.skipChannelsOf("Staff", List.of("#staff-chat", "#mod-log", "Voice Staff Room"));
        assertEquals(3, report.skipped().size());
        assertTrue(report.skipped().get(0).startsWith("#staff-chat: not tried."));
        assertTrue(report.skipped().get(0).contains("\"Staff\""));
        assertTrue(report.skipped().get(2).startsWith("Voice Staff Room"));
    }

    @Test
    void handledCountsEveryOutcomeAndCleanMeansNoFailureAndNoSkip() {
        BuildReport report = new BuildReport();
        assertTrue(report.clean());
        report.created("Role A");
        report.reused("Role B");
        assertTrue(report.clean());
        assertEquals(2, report.handled());
        report.failed("#x", FailureKind.OTHER, "");
        assertFalse(report.clean());
        assertEquals(3, report.handled());
        BuildReport other = new BuildReport();
        other.skipped("#y", "Time ran out.");
        assertFalse(other.clean());
        assertEquals(1, other.handled());
    }

    @Test
    void theReportListsCannotBeChangedFromOutside() {
        BuildReport report = new BuildReport();
        assertThrows(UnsupportedOperationException.class, () -> report.created().add("x"));
        assertThrows(UnsupportedOperationException.class, () -> report.skipped().add("x"));
    }

    // --- GuildBuildGuard -----------------------------------------------------------------------

    @Test
    void oneBuildPerServer() {
        GuildBuildGuard guard = new GuildBuildGuard();
        assertTrue(guard.tryStart("1"));
        assertFalse(guard.tryStart("1"));
        assertTrue(guard.isRunning("1"));
        assertTrue(guard.tryStart("2"));
        guard.finish("1");
        assertFalse(guard.isRunning("1"));
        assertTrue(guard.isRunning("2"));
        assertTrue(guard.tryStart("1"));
    }

    @Test
    void finishingTwiceOrForAnUnknownServerIsHarmless() {
        GuildBuildGuard guard = new GuildBuildGuard();
        guard.finish("nope");
        assertTrue(guard.tryStart("1"));
        guard.finish("1");
        guard.finish("1");
        assertTrue(guard.tryStart("1"));
    }

    @Test
    void exactlyOneOfManyRacingCallersWins() throws Exception {
        GuildBuildGuard guard = new GuildBuildGuard();
        int threads = 32;
        CountDownLatch go = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        AtomicInteger winners = new AtomicInteger();
        for (int i = 0; i < threads; i++) {
            new Thread(() -> {
                try {
                    go.await();
                    if (guard.tryStart("1")) winners.incrementAndGet();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            }).start();
        }
        go.countDown();
        done.await();
        assertEquals(1, winners.get());
    }
}
