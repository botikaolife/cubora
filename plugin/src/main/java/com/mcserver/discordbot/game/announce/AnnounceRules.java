package com.mcserver.discordbot.game.announce;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.IntUnaryOperator;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The rules of the automatic announcements as pure functions, so they can be unit tested without a server. */
public final class AnnounceRules {

    public static final int DEFAULT_INTERVAL_SECONDS = 300;
    public static final int MIN_INTERVAL_SECONDS = 30;
    public static final int MAX_INTERVAL_SECONDS = 86_400;
    public static final int MAX_TEXT = 256;
    public static final int MAX_MESSAGES = 50;
    public static final int MAX_PERMISSION = 100;
    public static final int MAX_WORLD = 64;

    /** The placeholders a message may use. Anything else between percent signs is left as written. */
    public static final List<String> PLACEHOLDERS = List.of("player", "online", "max", "world");

    private static final Set<String> KEYS = Set.of("text", "permission", "worlds");
    private static final Pattern PLACEHOLDER = Pattern.compile("%([a-z_]+)%", Pattern.CASE_INSENSITIVE);
    private static final Pattern PERMISSION = Pattern.compile("[a-z0-9_.:*-]+");

    private AnnounceRules() { }

    /** The messages read from the config and what was wrong with the others (numbers count from 1). */
    public record Parsed(List<Announcement> messages, List<String> problems) { }

    /** The mode read from a config word, and the word when it was not a mode (null when it was fine). */
    public record ModeRead(AnnounceMode mode, String unknown) { }

    /** Seconds between two announcements, kept inside 30 to 86400 so a typo can neither flood chat nor never fire. */
    public static int intervalSeconds(long configured) {
        return (int) Math.max(MIN_INTERVAL_SECONDS, Math.min(MAX_INTERVAL_SECONDS, configured));
    }

    /** A missing word means {@code order}; an unknown word also means {@code order} and is reported. */
    public static ModeRead parseMode(String word) {
        if (word == null) return new ModeRead(AnnounceMode.ORDER, null);
        return AnnounceMode.byLabel(word)
                .map(m -> new ModeRead(m, null))
                .orElseGet(() -> new ModeRead(AnnounceMode.ORDER, word.strip()));
    }

    /**
     * Reads the configured message list. An entry is a plain text, or a section with {@code text} and optionally
     * {@code permission} (a node) and {@code worlds} (a name or a list). Parsing is strict: a message with an unknown
     * key, a wrong type, a blank or repeated key, a too long text, a blank permission or an empty world list is
     * skipped and named in {@code problems}, because a half-read restriction could show a staff message to everyone.
     * The other messages still count. A text with an unknown {@code %placeholder%} is kept and the typo is named.
     * A missing list (null) means no messages.
     */
    public static Parsed parse(List<?> configured) {
        List<Announcement> out = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        if (configured == null) return new Parsed(out, problems);
        int number = 0;
        for (Object entry : configured) {
            number++;
            if (out.size() >= MAX_MESSAGES) {
                problems.add("Only the first " + MAX_MESSAGES + " messages are used, the rest were skipped.");
                break;
            }
            String where = "Message " + number;
            if (entry instanceof String s) {
                add(out, problems, where, s, null, Set.of());
            } else if (entry instanceof Map<?, ?> map) {
                readSection(out, problems, where, map);
            } else {
                problems.add(where + " is skipped: it must be a text or a section with text.");
            }
        }
        return new Parsed(out, problems);
    }

    private static void readSection(List<Announcement> out, List<String> problems, String where, Map<?, ?> map) {
        Map<String, Object> values = new java.util.LinkedHashMap<>();
        for (Map.Entry<?, ?> e : map.entrySet()) {
            String key = String.valueOf(e.getKey()).strip().toLowerCase(Locale.ROOT);
            if (!KEYS.contains(key)) {
                problems.add(where + " is skipped: unknown key \"" + String.valueOf(e.getKey()).strip() + "\".");
                return;
            }
            if (values.containsKey(key)) {
                problems.add(where + " is skipped: the key \"" + key + "\" is written twice.");
                return;
            }
            values.put(key, e.getValue());
        }
        if (!(values.get("text") instanceof String text)) {
            problems.add(where + " is skipped: it needs a text.");
            return;
        }
        String permission = null;
        if (values.containsKey("permission")) {
            if (!(values.get("permission") instanceof String raw) || raw.isBlank()) {
                problems.add(where + " is skipped: permission must be a permission node.");
                return;
            }
            permission = raw.strip().toLowerCase(Locale.ROOT);
            if (permission.length() > MAX_PERMISSION || !PERMISSION.matcher(permission).matches()) {
                problems.add(where + " is skipped: \"" + raw.strip() + "\" is not a permission node.");
                return;
            }
        }
        Set<String> worlds = new LinkedHashSet<>();
        if (values.containsKey("worlds")) {
            Object raw = values.get("worlds");
            List<?> names = raw instanceof List<?> l ? l : java.util.Collections.singletonList(raw);
            for (Object n : names) {
                if (!(n instanceof String w) || w.isBlank() || w.strip().length() > MAX_WORLD
                        || w.strip().chars().anyMatch(Character::isWhitespace)) {
                    problems.add(where + " is skipped: worlds must be world names without spaces.");
                    return;
                }
                worlds.add(w.strip().toLowerCase(Locale.ROOT));
            }
            if (worlds.isEmpty()) {
                problems.add(where + " is skipped: worlds is empty, so nobody would see it. Remove the key for every world.");
                return;
            }
        }
        add(out, problems, where, text, permission, worlds);
    }

    private static void add(List<Announcement> out, List<String> problems, String where, String raw,
                            String permission, Set<String> worlds) {
        String text = cleanText(raw);
        if (text.isEmpty()) {
            problems.add(where + " is skipped: the text is empty.");
            return;
        }
        if (text.length() > MAX_TEXT) {
            problems.add(where + " is skipped: the text is " + text.length() + " characters, the limit is " + MAX_TEXT + ".");
            return;
        }
        for (String unknown : unknownPlaceholders(text)) {
            problems.add(where + " uses %" + unknown + "% which is not a placeholder (it will be shown as written).");
        }
        out.add(new Announcement(text, permission, worlds));
    }

    /**
     * A message text with control characters turned into spaces and white space collapsed. A {@code §} is turned into
     * {@code &}, so text pasted from a legacy config keeps its colours and {@code &} stays the one code syntax.
     */
    public static String cleanText(String raw) {
        if (raw == null) return "";
        return raw.replace('§', '&').replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ").strip();
    }

    /** The words between percent signs that are not in {@link #PLACEHOLDERS}, in order, once each. */
    public static List<String> unknownPlaceholders(String text) {
        Set<String> out = new LinkedHashSet<>();
        Matcher m = PLACEHOLDER.matcher(text == null ? "" : text);
        while (m.find()) {
            String word = m.group(1).toLowerCase(Locale.ROOT);
            if (!PLACEHOLDERS.contains(word)) out.add(word);
        }
        return new ArrayList<>(out);
    }

    /**
     * Turns {@code &a}-style codes into {@code §a}. Only the sixteen colours and the formats {@code k l m n o r} count
     * (so {@code &x} and {@code &z} stay as written) and {@code &&} is a literal {@code &}.
     */
    public static String colorize(String text) {
        if (text == null) return "";
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '&' && i + 1 < text.length()) {
                char next = text.charAt(i + 1);
                if (next == '&') {
                    sb.append('&');
                    i++;
                    continue;
                }
                if ("0123456789abcdefklmnor".indexOf(Character.toLowerCase(next)) >= 0) {
                    sb.append('§').append(Character.toLowerCase(next));
                    i++;
                    continue;
                }
            }
            sb.append(c);
        }
        return sb.toString();
    }

    /**
     * The text one player sees: colour codes first, then each known placeholder replaced in a single pass (so a value
     * that looks like a placeholder is never replaced again). A null world reads as an empty text.
     */
    public static String render(Announcement a, String player, int online, int max, String world) {
        Map<String, String> values = Map.of(
                "player", player == null ? "" : player,
                "online", Integer.toString(Math.max(0, online)),
                "max", Integer.toString(Math.max(0, max)),
                "world", world == null ? "" : world);
        String text = colorize(a.text());
        Matcher m = PLACEHOLDER.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String value = values.get(m.group(1).toLowerCase(Locale.ROOT));
            m.appendReplacement(sb, Matcher.quoteReplacement(value == null ? m.group() : value));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /**
     * True when a player may see the message: they stand in one of its worlds (or it has none) and hold its
     * permission (or it has none). A null world never matches a message limited to worlds.
     */
    public static boolean canSee(Announcement a, String world, Predicate<String> hasPermission) {
        if (!a.worlds().isEmpty()) {
            if (world == null || !a.worlds().contains(world.toLowerCase(Locale.ROOT))) return false;
        }
        return a.permission() == null || (hasPermission != null && hasPermission.test(a.permission()));
    }

    /**
     * The index of the message after {@code last} (-1 before the first). In order mode that is the next one, wrapping
     * to 0. In random mode it is a random one other than {@code last} when there are two or more; {@code random}
     * gives a number in 0 (inclusive) to its argument (exclusive). -1 when there are no messages.
     */
    public static int nextIndex(int count, int last, AnnounceMode mode, IntUnaryOperator random) {
        if (count <= 0) return -1;
        if (count == 1) return 0;
        if (mode == AnnounceMode.RANDOM) {
            if (last < 0 || last >= count) return clamp(random.applyAsInt(count), count);
            int pick = clamp(random.applyAsInt(count - 1), count - 1);
            return pick >= last ? pick + 1 : pick;
        }
        return Math.floorMod(last + 1, count);
    }

    private static int clamp(int v, int bound) {
        return Math.max(0, Math.min(bound - 1, v));
    }

    /**
     * Picks what to send now: the message {@link #nextIndex} chooses, or when nobody online can see it the next one in
     * list order that somebody can see (at most one lap). -1 when there is no message or none has an audience.
     */
    public static int pick(List<Announcement> messages, int last, AnnounceMode mode, IntUnaryOperator random,
                           Predicate<Announcement> hasAudience) {
        int count = messages == null ? 0 : messages.size();
        int start = nextIndex(count, last, mode, random);
        if (start < 0) return -1;
        for (int step = 0; step < count; step++) {
            int index = (start + step) % count;
            if (hasAudience.test(messages.get(index))) return index;
        }
        return -1;
    }
}
