package com.mcserver.discordbot.setup;

import java.util.ArrayList;
import java.util.List;

/**
 * Text for the final {@code /setup} summary. Pure, so Discord's size limits are tested without JDA: a field value
 * holds at most 1024 characters, a field name 256, an embed title 256, a footer 2048, a description 4096 and the
 * whole embed 6000. Every field is cut by whole lines and says how many it left out.
 */
public final class SummaryView {

    /** Room kept for one field value; Discord allows 1024. */
    public static final int FIELD_MAX = 940;
    /** One line of a field, cut with an ellipsis. */
    public static final int LINE_MAX = 150;
    /** Most of a failure message that goes into the "Setup stopped" description. */
    public static final int ERROR_MAX = 500;
    /** Longest theme name that goes into the title. */
    public static final int NAME_MAX = 100;

    public static final String FOOTER = "Change anything later: run /setup again";

    private SummaryView() { }

    /** One field of the summary embed. */
    public record Field(String name, String value) { }

    /** The fields in the order they are shown; "Problems" and "Not tried" only when there is something to say. */
    public static List<Field> fields(List<String> configured, List<String> failed, List<String> skipped) {
        List<Field> out = new ArrayList<>();
        if (!configured.isEmpty()) out.add(new Field("Switched on for you", lines(configured)));
        if (!failed.isEmpty()) out.add(new Field("Problems (" + failed.size() + ")", lines(failed)));
        if (!skipped.isEmpty()) out.add(new Field("Not tried (" + skipped.size() + ")", lines(skipped)));
        return out;
    }

    /** One sentence with the numbers; a number of zero is left out. */
    public static String counts(int created, int restyled, int reused) {
        List<String> parts = new ArrayList<>();
        if (created > 0) parts.add("**" + created + "** made");
        if (restyled > 0) parts.add("**" + restyled + "** got the new look");
        if (reused > 0) parts.add("**" + reused + "** kept as they were");
        return parts.isEmpty() ? "Nothing had to be changed." : String.join(", ", parts) + ".";
    }

    public static String title(boolean clean, String themeName) {
        String name = cut(themeName == null ? "" : themeName, NAME_MAX);
        return (clean ? "✨ Your server is ready: " : "⚠️ Setup finished with problems: ") + name;
    }

    /** The description of the "Setup stopped" embed; the message is cut, and a missing one is not printed as "null". */
    public static String stopped(String message) {
        String why = message == null || message.isBlank() ? "no further detail" : cut(message.strip(), ERROR_MAX);
        return "Something went wrong: " + why
                + "\nWhatever was created before the error is still there. Running `/setup` again only adds what's missing.";
    }

    /**
     * What goes into the channel when the summary could not be shown any other way. It carries counts only: the
     * channel may be one where the names of staff channels do not belong.
     */
    public static String fallbackNotice(String mention, int created, int failed, int skipped) {
        StringBuilder out = new StringBuilder(mention).append(" I finished the server setup but could not show you the summary. ")
                .append(created).append(" created");
        if (failed > 0) out.append(", ").append(failed).append(" failed");
        if (skipped > 0) out.append(", ").append(skipped).append(" not tried");
        out.append(". Run `/setup` again to see what is still missing; it only adds what is not there.");
        return out.toString();
    }

    /** One bullet per item, each cut to {@link #LINE_MAX}; the whole value stays under {@link #FIELD_MAX} characters. */
    public static String lines(List<String> items) {
        if (items.isEmpty()) return "None";
        StringBuilder out = new StringBuilder();
        int shown = 0;
        for (String item : items) {
            String line = "• " + cut(item, LINE_MAX) + "\n";
            String more = "…and " + (items.size() - shown - 1) + " more";
            boolean last = shown == items.size() - 1;
            if (out.length() + line.length() + (last ? 0 : more.length()) > FIELD_MAX) break;
            out.append(line);
            shown++;
        }
        if (shown < items.size()) out.append("…and ").append(items.size() - shown).append(" more");
        return out.toString().stripTrailing();
    }

    private static String cut(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
