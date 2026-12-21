package com.mcserver.discordbot.game.social;

import java.util.regex.Pattern;

/** Pure rules for nicknames and private messages, unit tested without a server. */
public final class SocialRules {

    public static final int MIN_NICK = 3;
    public static final int MAX_MESSAGE = 256;
    private static final Pattern COLOR = Pattern.compile("(?i)&[0-9a-fk-or]");
    private static final Pattern VISIBLE = Pattern.compile("[A-Za-z0-9_]+");

    /** Outcome of checking a nickname. {@code value} is what to store (colour codes kept only when allowed). */
    public record Nick(String value, String error) {
        public boolean ok() { return error == null; }
    }

    private SocialRules() { }

    /** The nickname without {@code &} colour codes. */
    public static String strip(String raw) {
        return COLOR.matcher(raw).replaceAll("");
    }

    /**
     * Checks a requested nickname: {@value #MIN_NICK} to {@code maxLength} letters, digits or underscores once colour
     * codes are removed; colour codes only with {@code colours}.
     */
    public static Nick nick(String raw, int maxLength, boolean colours) {
        if (raw == null || raw.isBlank()) return new Nick(null, "Give a nickname, or use /nick off.");
        String value = raw.strip();
        if (!colours && COLOR.matcher(value).find()) return new Nick(null, "You may not use colours in your nickname.");
        String visible = strip(value);
        if (visible.length() < MIN_NICK || visible.length() > maxLength) {
            return new Nick(null, "A nickname is " + MIN_NICK + " to " + maxLength + " characters long.");
        }
        if (!VISIBLE.matcher(visible).matches()) return new Nick(null, "A nickname may only use letters, digits and _.");
        if (value.length() > 64) return new Nick(null, "That nickname has too many colour codes.");
        return new Nick(value, null);
    }

    /** Turns {@code &} codes into section-sign codes for display. */
    public static String colour(String raw) {
        StringBuilder out = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '&' && i + 1 < raw.length() && "0123456789abcdefklmnorABCDEFKLMNOR".indexOf(raw.charAt(i + 1)) >= 0) {
                out.append('\u00a7').append(Character.toLowerCase(raw.charAt(i + 1)));
                i++;
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** A private message trimmed to {@value #MAX_MESSAGE} characters, or null when empty. */
    public static String message(String[] words, int from) {
        if (words.length <= from) return null;
        String text = String.join(" ", java.util.Arrays.copyOfRange(words, from, words.length)).strip();
        if (text.isEmpty()) return null;
        return text.length() > MAX_MESSAGE ? text.substring(0, MAX_MESSAGE) : text;
    }
}
