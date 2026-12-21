package com.mcserver.discordbot.setup;

import java.time.Duration;
import java.util.function.LongSupplier;

/**
 * Decides, before each Discord call of a build, whether to make it. The builder asks {@link #blockReason}
 * and reports what it gets; it never sleeps or retries (JDA's rate limiter spaces the calls).
 *
 * Stops for three reasons: the time budget is spent, too many calls failed in a row, or the server is at a
 * Discord limit for that kind of item (the other kind still goes on). The budget is shorter than the 15
 * minutes Discord keeps a button reply editable, so the summary can still be shown in the same message.
 */
public final class BuildControl {

    /** How long a build may run. */
    public static final Duration DEFAULT_BUDGET = Duration.ofMinutes(10);
    /** How long Discord lets the bot edit the reply to a button press. */
    public static final Duration HOOK_LIFETIME = Duration.ofMinutes(15);
    public static final int DEFAULT_MAX_CONSECUTIVE = 3;
    public static final Duration DEFAULT_PROGRESS_EVERY = Duration.ofSeconds(5);

    private final LongSupplier nanos;
    private final long startNanos;
    private final long budgetNanos;
    private final int maxConsecutive;
    private final long progressEveryNanos;

    private long lastProgressNanos;
    private int consecutive;
    private boolean roleLimit;
    private boolean channelLimit;
    private String stopReason;

    public BuildControl(LongSupplier nanos, Duration budget, int maxConsecutive, Duration progressEvery) {
        if (budget.isNegative() || budget.isZero()) throw new IllegalArgumentException("budget must be positive");
        if (budget.compareTo(HOOK_LIFETIME) >= 0) {
            throw new IllegalArgumentException("budget must be shorter than the " + HOOK_LIFETIME.toMinutes() + " minutes a reply stays editable");
        }
        if (maxConsecutive < 1) throw new IllegalArgumentException("maxConsecutive must be at least 1");
        this.nanos = nanos;
        this.startNanos = nanos.getAsLong();
        this.lastProgressNanos = startNanos;
        this.budgetNanos = budget.toNanos();
        this.maxConsecutive = maxConsecutive;
        this.progressEveryNanos = progressEvery.toNanos();
    }

    public static BuildControl standard() {
        return new BuildControl(System::nanoTime, DEFAULT_BUDGET, DEFAULT_MAX_CONSECUTIVE, DEFAULT_PROGRESS_EVERY);
    }

    /** Null if a call for this kind of item may be made. Otherwise why not, in one sentence for the report. */
    public String blockReason(SetupPlanner.Type type) {
        if (stopReason == null && nanos.getAsLong() - startNanos >= budgetNanos) {
            stopReason = "The build ran for " + (budgetNanos / 60_000_000_000L) + " minutes and was stopped. Run /setup again to add the rest.";
        }
        if (stopReason != null) return stopReason;
        if (type == SetupPlanner.Type.ROLE && roleLimit) return FailureKind.ROLE_LIMIT.hint();
        if (type != SetupPlanner.Type.ROLE && channelLimit) return FailureKind.CHANNEL_LIMIT.hint();
        return null;
    }

    /** True once the build has stopped for good (time or repeated failures), as opposed to one kind being full. */
    public boolean stopped() {
        return stopReason != null;
    }

    /** A call went through. */
    public void succeeded() {
        consecutive = 0;
    }

    /** A call failed. A limit blocks its kind of item and does not count towards the failures in a row. */
    public void failed(FailureKind kind) {
        if (kind.blocksRoles()) {
            roleLimit = true;
            return;
        }
        if (kind.blocksChannels()) {
            channelLimit = true;
            return;
        }
        consecutive++;
        if (consecutive >= maxConsecutive && stopReason == null) {
            stopReason = "Stopped after " + consecutive + " failed requests in a row. " + kind.hint() + " Fix that, then run /setup again to add the rest.";
        }
    }

    /** True at most once per interval, so the progress message is not edited faster than Discord allows. */
    public boolean progressDue() {
        long now = nanos.getAsLong();
        if (now - lastProgressNanos < progressEveryNanos) return false;
        lastProgressNanos = now;
        return true;
    }

    /** The line for the progress message. */
    public static String progressLine(int handled, int total) {
        int shown = Math.min(handled, total);
        return "Working: " + shown + " of " + total + " done";
    }
}
