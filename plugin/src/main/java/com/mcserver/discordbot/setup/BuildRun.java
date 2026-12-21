package com.mcserver.discordbot.setup;

import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Runs the Discord calls of one build under a {@link BuildControl} and writes what happened into a
 * {@link BuildReport}. Pure: the call is a lambda and the Discord error code is read by a function the
 * caller supplies ({@link ServerBuilder} reads it from {@code ErrorResponseException}), so the rules run
 * without JDA.
 *
 * <p>Rules: before every call the control is asked; a refused item goes into the skipped list with the
 * reason, never into failed. A call that worked resets the failures in a row; a failed call is sorted by
 * {@link FailureKind} and told to the control. One worker thread uses one run; it is not thread safe.
 */
public final class BuildRun {

    /** One Discord call, e.g. {@code () -> action.complete()}. */
    @FunctionalInterface
    public interface Call<T> {
        T run();
    }

    /** What one call did: its value, or why there is none. */
    public record Attempt<T>(T value, FailureKind failure, String detail, String blockedReason) {
        public boolean ok() {
            return failure == null && blockedReason == null;
        }

        public boolean blocked() {
            return blockedReason != null;
        }
    }

    private final BuildControl control;
    private final BuildReport report;
    private final Function<RuntimeException, Integer> codeOf;
    private final Consumer<BuildReport> progress;

    /**
     * @param codeOf   Discord's JSON error code of a failure, or 0 when it carries none
     * @param progress called after an item when a progress message is due (at most every
     *                 {@link BuildControl#DEFAULT_PROGRESS_EVERY}); may be null
     */
    public BuildRun(BuildControl control, BuildReport report, Function<RuntimeException, Integer> codeOf,
                    Consumer<BuildReport> progress) {
        this.control = control;
        this.report = report;
        this.codeOf = codeOf;
        this.progress = progress;
    }

    public BuildReport report() {
        return report;
    }

    public BuildControl control() {
        return control;
    }

    /**
     * Asks the control whether a call for this kind of item may be made. If not, lists the item as skipped
     * and returns true; the caller must then make no call.
     */
    public boolean refused(SetupPlanner.Type type, String label) {
        String reason = control.blockReason(type);
        if (reason == null) return false;
        report.skipped(label, reason);
        return true;
    }

    /** Runs the call and tells the control. Writes nothing into the report: the caller decides how to word it. */
    public <T> Attempt<T> call(SetupPlanner.Type type, Call<T> call) {
        String reason = control.blockReason(type);
        if (reason != null) return new Attempt<>(null, null, null, reason);
        try {
            T value = call.run();
            control.succeeded();
            return new Attempt<>(value, null, null, null);
        } catch (RuntimeException e) {
            FailureKind kind = FailureKind.classify(codeOf.apply(e));
            control.failed(kind);
            return new Attempt<>(null, kind, e.getMessage(), null);
        }
    }

    /**
     * The usual case: ask, call, and report. Returns the value, or null when the item was skipped or failed
     * (the report already says which).
     */
    public <T> T attempt(SetupPlanner.Type type, String label, Call<T> call) {
        Attempt<T> result = call(type, call);
        if (result.blocked()) {
            report.skipped(label, result.blockedReason());
            return null;
        }
        if (!result.ok()) {
            report.failed(label, result.failure(), result.detail());
            return null;
        }
        return result.value();
    }

    /** Call after each item: hands the report to the progress listener when one is due. */
    public void tick() {
        if (progress != null && control.progressDue()) progress.accept(report);
    }
}
