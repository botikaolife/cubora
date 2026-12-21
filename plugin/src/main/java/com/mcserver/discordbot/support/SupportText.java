package com.mcserver.discordbot.support;

/**
 * Pure text rules for suggestions, reports and ticket reasons. Text that is too long is
 * <b>refused with the limit named</b>, never cut, so nobody's words are lost without a word.
 * Discord limits behind the numbers: an embed description 4096, a field value 1024.
 */
public final class SupportText {

    public static final int SUGGESTION_MAX = 1000;
    public static final int REPORT_REASON_MAX = 1000;
    public static final int TICKET_REASON_MAX = 500;

    private SupportText() { }

    /** The cleaned text, or an error to show the member (exactly one of the two is non-null). */
    public record Cleaned(String text, String error) {
        public boolean ok() { return error == null; }
    }

    /**
     * Strips control characters (a line break stays), trims every line, collapses blank-line runs
     * to one, breaks {@code @everyone} and {@code @here} so a copy sent as plain text pings nobody,
     * then checks the length.
     *
     * @param what how the member's text is called in the messages, e.g. "suggestion"
     */
    public static Cleaned clean(String raw, int max, String what) {
        if (max < 1) throw new IllegalArgumentException("max must be at least 1");
        String name = (what == null || what.isBlank()) ? "text" : what.trim();
        if (raw == null) return new Cleaned(null, "Please include your " + name + ".");

        StringBuilder out = new StringBuilder();
        int blankRun = 0;
        for (String line : raw.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1)) {
            String kept = stripControls(line).strip();
            if (kept.isEmpty()) {
                blankRun++;
                continue;
            }
            if (out.length() > 0) out.append(blankRun > 0 ? "\n\n" : "\n");
            blankRun = 0;
            out.append(kept);
        }
        String text = defuse(out.toString());
        if (text.isEmpty()) return new Cleaned(null, "Please include your " + name + ".");
        int length = text.codePointCount(0, text.length());
        if (length > max) {
            return new Cleaned(null, "Your " + name + " is " + length + " characters; the limit is " + max
                    + ". Please shorten it.");
        }
        return new Cleaned(text, null);
    }

    /** Puts a zero-width space after the {@code @} of a mass mention. Other text is unchanged. */
    public static String defuse(String text) {
        if (text == null) return "";
        return text.replaceAll("(?i)@(everyone|here)", "@\u200B$1");
    }

    private static String stripControls(String line) {
        StringBuilder sb = new StringBuilder(line.length());
        line.codePoints().forEach(cp -> {
            if (cp == '\t') sb.append(' ');
            else if (!Character.isISOControl(cp)) sb.appendCodePoint(cp);
        });
        return sb.toString();
    }
}
