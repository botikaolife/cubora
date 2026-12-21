package com.mcserver.discordbot.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/** Session 10B2a: the rules that run a build's Discord calls under the time, failure and limit budget. */
class BuildRunTest {

    private static final long MINUTE = 60_000_000_000L;
    private static final long SECOND = 1_000_000_000L;

    /** A failure that carries a Discord code, as ServerBuilder reads it from ErrorResponseException. */
    private static final class Coded extends RuntimeException {
        private static final long serialVersionUID = 1L;

        final int code;

        Coded(int code, String message) {
            super(message);
            this.code = code;
        }
    }

    private static int codeOf(RuntimeException e) {
        return e instanceof Coded c ? c.code : 0;
    }

    private static BuildRun run(AtomicLong clock, List<BuildReport> progress) {
        BuildControl control = new BuildControl(clock::get, Duration.ofMinutes(10), 3, Duration.ofSeconds(5));
        return new BuildRun(control, new BuildReport(), BuildRunTest::codeOf, progress == null ? null : progress::add);
    }

    private static String boom(int code, String message) {
        throw new Coded(code, message);
    }

    @Test
    void aWorkingCallReturnsItsValueAndWritesNothingItself() {
        BuildRun run = run(new AtomicLong(), null);
        String id = run.attempt(SetupPlanner.Type.TEXT, "#general", () -> "123");
        assertEquals("123", id);
        // created() is the caller's word: attempt only reports skipped and failed.
        assertEquals(0, run.report().handled());
    }

    @Test
    void aFailedCallIsSortedByDiscordCodeAndKeepsDiscordsWording() {
        BuildRun run = run(new AtomicLong(), null);
        String id = run.attempt(SetupPlanner.Type.TEXT, "#rules", () -> boom(50013, "Missing Permissions"));
        assertNull(id);
        assertEquals(1, run.report().failed().size());
        String line = run.report().failed().get(0);
        assertTrue(line.startsWith("#rules: " + FailureKind.PERMISSION.hint()), line);
        assertTrue(line.endsWith("(Missing Permissions)"), line);
        assertTrue(run.report().skipped().isEmpty());
    }

    @Test
    void aFailureWithNoCodeIsOther() {
        BuildRun run = run(new AtomicLong(), null);
        run.attempt(SetupPlanner.Type.ROLE, "Role X", () -> boom(0, null));
        assertEquals("Role X: " + FailureKind.OTHER.hint(), run.report().failed().get(0));
    }

    @Test
    void threeFailuresInARowStopTheBuildAndTheNextItemIsNotTried() {
        BuildRun run = run(new AtomicLong(), null);
        AtomicInteger calls = new AtomicInteger();
        for (int i = 1; i <= 3; i++) {
            run.attempt(SetupPlanner.Type.TEXT, "#c" + i, () -> {
                calls.incrementAndGet();
                return boom(50013, "no");
            });
        }
        assertEquals(3, calls.get());
        assertTrue(run.control().stopped());

        assertNull(run.attempt(SetupPlanner.Type.TEXT, "#c4", () -> {
            calls.incrementAndGet();
            return "x";
        }));
        assertEquals(3, calls.get(), "the fourth call must not be made");
        assertEquals(3, run.report().failed().size());
        assertEquals(1, run.report().skipped().size());
        assertTrue(run.report().skipped().get(0).startsWith("#c4: not tried. Stopped after 3 failed requests in a row."));
    }

    @Test
    void aSuccessResetsTheFailuresInARow() {
        BuildRun run = run(new AtomicLong(), null);
        for (int round = 0; round < 3; round++) {
            run.attempt(SetupPlanner.Type.TEXT, "#a", () -> boom(50013, "no"));
            run.attempt(SetupPlanner.Type.TEXT, "#b", () -> boom(50013, "no"));
            run.attempt(SetupPlanner.Type.TEXT, "#ok", () -> "id");
        }
        assertFalse(run.control().stopped());
        assertEquals(6, run.report().failed().size());
        assertTrue(run.report().skipped().isEmpty());
    }

    @Test
    void theRoleLimitBlocksRolesOnlyAndIsNotCountedAsAFailureInARow() {
        BuildRun run = run(new AtomicLong(), null);
        run.attempt(SetupPlanner.Type.ROLE, "Role A", () -> boom(30005, "Maximum number of roles reached"));
        assertFalse(run.control().stopped());

        AtomicInteger roleCalls = new AtomicInteger();
        assertNull(run.attempt(SetupPlanner.Type.ROLE, "Role B", () -> {
            roleCalls.incrementAndGet();
            return "x";
        }));
        assertEquals(0, roleCalls.get());
        assertEquals("Role B: not tried. " + FailureKind.ROLE_LIMIT.hint(), run.report().skipped().get(0));

        // Channels still go on.
        assertEquals("55", run.attempt(SetupPlanner.Type.TEXT, "#general", () -> "55"));
        assertEquals("66", run.attempt(SetupPlanner.Type.CATEGORY, "Category Info", () -> "66"));
    }

    @Test
    void theChannelLimitBlocksCategoriesAndChannelsOfBothKindsButNotRoles() {
        BuildRun run = run(new AtomicLong(), null);
        run.attempt(SetupPlanner.Type.TEXT, "#a", () -> boom(30013, "Maximum number of guild channels reached"));
        assertFalse(run.control().stopped());
        assertTrue(run.refused(SetupPlanner.Type.CATEGORY, "Category C"));
        assertTrue(run.refused(SetupPlanner.Type.VOICE, "Voice V"));
        assertTrue(run.refused(SetupPlanner.Type.TEXT, "#b"));
        assertFalse(run.refused(SetupPlanner.Type.ROLE, "Role R"));
        assertEquals(3, run.report().skipped().size());
    }

    @Test
    void theTimeBudgetStopsTheBuildBeforeTheNextCall() {
        AtomicLong clock = new AtomicLong();
        BuildRun run = run(clock, null);
        assertEquals("a", run.attempt(SetupPlanner.Type.TEXT, "#a", () -> "a"));
        clock.set(10 * MINUTE);
        AtomicInteger calls = new AtomicInteger();
        assertNull(run.attempt(SetupPlanner.Type.TEXT, "#b", () -> {
            calls.incrementAndGet();
            return "b";
        }));
        assertEquals(0, calls.get());
        assertTrue(run.report().skipped().get(0).contains("ran for 10 minutes"));
    }

    @Test
    void justUnderTheBudgetStillRuns() {
        AtomicLong clock = new AtomicLong();
        BuildRun run = run(clock, null);
        clock.set(10 * MINUTE - 1);
        assertEquals("a", run.attempt(SetupPlanner.Type.TEXT, "#a", () -> "a"));
    }

    @Test
    void refusedListsTheItemAsSkippedOnlyWhenBlocked() {
        BuildRun run = run(new AtomicLong(), null);
        assertFalse(run.refused(SetupPlanner.Type.TEXT, "#a"));
        assertEquals(0, run.report().handled());
    }

    @Test
    void callWritesNothingIntoTheReportEvenOnFailure() {
        BuildRun run = run(new AtomicLong(), null);
        BuildRun.Attempt<String> failed = run.call(SetupPlanner.Type.ROLE, () -> boom(50013, "no"));
        assertFalse(failed.ok());
        assertFalse(failed.blocked());
        assertEquals(FailureKind.PERMISSION, failed.failure());
        assertEquals("no", failed.detail());
        assertEquals(0, run.report().handled());
        // but the control was told: two more failures stop the build
        run.call(SetupPlanner.Type.ROLE, () -> boom(50013, "no"));
        run.call(SetupPlanner.Type.ROLE, () -> boom(50013, "no"));
        assertTrue(run.control().stopped());
    }

    @Test
    void callReturnsTheBlockReasonWithoutMakingTheCall() {
        AtomicLong clock = new AtomicLong();
        BuildRun run = run(clock, null);
        clock.set(11 * MINUTE);
        AtomicInteger calls = new AtomicInteger();
        BuildRun.Attempt<String> attempt = run.call(SetupPlanner.Type.TEXT, () -> {
            calls.incrementAndGet();
            return "x";
        });
        assertTrue(attempt.blocked());
        assertFalse(attempt.ok());
        assertNull(attempt.failure());
        assertEquals(0, calls.get());
    }

    @Test
    void anErrorThatIsNotARuntimeExceptionIsNotSwallowed() {
        BuildRun run = run(new AtomicLong(), null);
        try {
            run.attempt(SetupPlanner.Type.TEXT, "#a", () -> {
                throw new StackOverflowError();
            });
            throw new AssertionError("should have propagated");
        } catch (StackOverflowError expected) {
            assertEquals(0, run.report().failed().size());
        }
    }

    @Test
    void progressIsHandedOverAtMostEveryFiveSecondsAndGetsTheLiveReport() {
        AtomicLong clock = new AtomicLong();
        List<BuildReport> seen = new ArrayList<>();
        BuildRun run = run(clock, seen);
        run.tick();
        assertTrue(seen.isEmpty(), "nothing is due at the start");
        clock.set(4 * SECOND);
        run.tick();
        assertTrue(seen.isEmpty());
        clock.set(5 * SECOND);
        run.tick();
        assertEquals(1, seen.size());
        assertSame(run.report(), seen.get(0));
        run.tick();
        assertEquals(1, seen.size(), "the interval restarts after a message");
        clock.set(10 * SECOND);
        run.tick();
        assertEquals(2, seen.size());
    }

    @Test
    void tickWithoutAListenerDoesNothingAndDoesNotUseUpTheInterval() {
        AtomicLong clock = new AtomicLong();
        BuildRun run = run(clock, null);
        clock.set(6 * SECOND);
        run.tick();
        assertEquals(0, run.report().handled());
    }
}
