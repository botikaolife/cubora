package com.mcserver.discordbot.bridge;

/** Cleans Discord text before it reaches Minecraft chat. Pure. */
public final class BridgeInbound {

    private BridgeInbound() { }

    /**
     * Removes colour codes, control characters, line breaks and text-direction overrides (which can make
     * a line read as if someone else wrote it), then caps the length.
     */
    public static String sanitize(String input, int maxLength) {
        String cleaned = input
                // Remove the section sign AND the code character after it, so "\u00a7cred" becomes "red".
                .replaceAll("\u00a7.?", "")
                .replaceAll("&[0-9a-fk-orA-FK-OR]", "")
                .replaceAll("[\\p{Cc}\\u2028\\u2029]", " ")
                .replaceAll("[\\u061c\\u200e\\u200f\\u202a-\\u202e\\u2066-\\u2069]", "")
                .trim();
        return cleaned.length() > maxLength ? cut(cleaned, maxLength) + "…" : cleaned;
    }

    /** The line to relay: the cleaned text plus a marker for files and stickers. Blank = nothing to relay. */
    public static String line(String content, int attachments, int stickers, int maxLength) {
        StringBuilder out = new StringBuilder(sanitize(content, maxLength));
        if (attachments > 0) add(out, attachments == 1 ? "[attachment]" : "[" + attachments + " attachments]");
        if (stickers > 0) add(out, "[sticker]");
        return out.toString();
    }

    private static void add(StringBuilder out, String marker) {
        if (out.length() > 0) out.append(' ');
        out.append(marker);
    }

    /** At most {@code max} chars without splitting a surrogate pair (emoji). */
    static String cut(String text, int max) {
        if (text.length() <= max) return text;
        int end = max > 0 && Character.isHighSurrogate(text.charAt(max - 1)) ? max - 1 : max;
        return text.substring(0, end);
    }
}
