package com.mcserver.discordbot.game.chat;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Pure chat filter rules, unit tested without a server. Each check has its own switch, given in {@link Checks}.
 */
public final class ChatFilterRules {

    /** Which checks run, and their limits. */
    public record Checks(boolean words, List<String> blocked, boolean caps, int capsPercent, boolean links,
                         boolean spam, long spamSeconds) { }

    /** What happens to one message. {@code text} is the message to send when it is not blocked (maybe changed). */
    public record Verdict(boolean blocked, String reason, String text) {
        static Verdict pass(String text) { return new Verdict(false, null, text); }
        static Verdict block(String reason) { return new Verdict(true, reason, null); }
    }

    /** The previous message of the same player, for the spam check. Null when there is none. */
    public record Last(String text, long atMillis) { }

    public static final int MIN_CAPS_LETTERS = 6;
    private static final Pattern LINK = Pattern.compile(
            "(?i)(https?://|www\\.)\\S+|\\b[a-z0-9-]{2,}\\.(com|net|org|gg|io|me|xyz|co|uk|de|ru|tv|info|biz|online|site|club)\\b");

    private ChatFilterRules() { }

    public static Verdict check(String message, Checks checks, Last last, long nowMillis) {
        String text = message;
        if (checks.spam() && last != null) {
            long gap = nowMillis - last.atMillis();
            if (gap < checks.spamSeconds() * 1000L && normalise(last.text()).equals(normalise(text))) {
                return Verdict.block("Please don't repeat the same message.");
            }
            if (gap < 500) return Verdict.block("You are sending messages too fast.");
        }
        if (checks.links() && hasLink(text)) return Verdict.block("Links are not allowed in chat.");
        if (checks.words()) text = censor(text, checks.blocked());
        if (checks.caps() && tooLoud(text, checks.capsPercent())) text = text.toLowerCase(Locale.ROOT);
        return Verdict.pass(text);
    }

    public static boolean hasLink(String text) {
        return LINK.matcher(text).find();
    }

    /** Replaces each blocked word (any case, inside other words too) with asterisks. */
    public static String censor(String text, List<String> blocked) {
        String out = text;
        for (String word : blocked) {
            if (word == null || word.isBlank()) continue;
            Pattern p = Pattern.compile(Pattern.quote(word.strip()), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            out = p.matcher(out).replaceAll(m -> "*".repeat(m.group().length()));
        }
        return out;
    }

    /** True when at least {@value #MIN_CAPS_LETTERS} letters are present and more than {@code percent}% are capitals. */
    public static boolean tooLoud(String text, int percent) {
        int letters = 0;
        int upper = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isLetter(c)) {
                letters++;
                if (Character.isUpperCase(c)) upper++;
            }
        }
        return letters >= MIN_CAPS_LETTERS && upper * 100 > percent * letters;
    }

    private static String normalise(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").strip();
    }
}
