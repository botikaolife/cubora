package com.mcserver.discordbot.setup;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What a build did, item by item. Nothing is dropped silently: an item that was not attempted is listed with
 * the reason, so the summary can tell "failed" from "never tried".
 */
public final class BuildReport {

    private final List<String> created = new ArrayList<>();
    private final List<String> restyled = new ArrayList<>();
    private final List<String> reused = new ArrayList<>();
    private final List<String> failed = new ArrayList<>();
    private final List<String> skipped = new ArrayList<>();

    /** The name an item is shown under, the same in the preview, the summary and the problems list. */
    public static String label(SetupPlanner.Type type, String name) {
        return switch (type) {
            case ROLE -> "Role " + name;
            case CATEGORY -> "Category " + name;
            case VOICE -> "Voice " + name;
            case TEXT -> "#" + name;
        };
    }

    public void created(String label) {
        created.add(label);
    }

    /** It was there and got the theme's name and colour. */
    public void restyled(String label) {
        restyled.add(label);
    }

    public void reused(String label) {
        reused.add(label);
    }

    /** A failed call: the item, what kind of failure, and Discord's own wording when it gave any. */
    public void failed(String label, FailureKind kind, String detail) {
        String extra = detail == null || detail.isBlank() ? "" : " (" + detail.trim() + ")";
        failed.add(label + ": " + kind.hint() + extra);
    }

    /** An item the build never tried, with the reason. Not a failure of that item. */
    public void skipped(String label, String reason) {
        skipped.add(label + ": not tried. " + reason);
    }

    /** Every channel of a category that could not be made: each is listed, so a binding to one is explained. */
    public void skipChannelsOf(String categoryName, List<String> channelLabels) {
        for (String label : channelLabels) {
            skipped(label, "Its category \"" + categoryName + "\" was not made.");
        }
    }

    public List<String> created() { return Collections.unmodifiableList(created); }

    public List<String> restyled() { return Collections.unmodifiableList(restyled); }

    public List<String> reused() { return Collections.unmodifiableList(reused); }

    public List<String> failed() { return Collections.unmodifiableList(failed); }

    public List<String> skipped() { return Collections.unmodifiableList(skipped); }

    /** Items handled so far, whatever the outcome. Drives the progress line. */
    public int handled() {
        return created.size() + restyled.size() + reused.size() + failed.size() + skipped.size();
    }

    /** True if everything asked for was created or already there. */
    public boolean clean() {
        return failed.isEmpty() && skipped.isEmpty();
    }
}
