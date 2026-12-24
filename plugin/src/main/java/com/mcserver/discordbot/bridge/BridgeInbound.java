package com.mcserver.discordbot.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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

    /** A piece of a line for Minecraft chat. @param url what a click opens, or null for plain words */
    public record Part(String text, String url) { }

    /** A file on a Discord message. */
    public record File(String url, boolean image, boolean video) { }

    /** Links that go into Minecraft: http or https, no spaces, quotes or control characters. */
    private static final Pattern LINK = Pattern.compile("https?://[^\\s<>\"\\p{Cntrl}]+");

    /**
     * The message for Minecraft chat: cleaned words, and every link, picture and file as one short word that opens it.
     * An empty list means there is nothing to relay. The words together stay under {@code maxLength}.
     */
    public static List<Part> parts(String content, List<File> files, int stickers, int maxLength) {
        List<Part> out = new ArrayList<>();
        Matcher link = LINK.matcher(content);
        int from = 0;
        int left = maxLength;
        while (link.find()) {
            left -= words(out, content.substring(from, link.start()), left);
            out.add(new Part("[link]", link.group()));
            from = link.end();
        }
        words(out, content.substring(from), left);
        for (File file : files) out.add(new Part(file.image() ? "[picture]" : file.video() ? "[video]" : "[file]", file.url()));
        if (stickers > 0) out.add(new Part("[sticker]", null));
        return out;
    }

    /** Adds the cleaned text if there is any and room for it. @return how much of the room it took */
    private static int words(List<Part> out, String text, int room) {
        String clean = room <= 0 ? "" : sanitize(text, room);
        if (clean.isEmpty()) return 0;
        out.add(new Part(clean, null));
        return clean.length();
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
