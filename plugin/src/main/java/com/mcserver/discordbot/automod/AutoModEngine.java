package com.mcserver.discordbot.automod;

import com.mcserver.discordbot.game.ops.WaveDetector;

import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decides whether a message breaks an automod rule. No Discord types in here: the listener turns a message
 * into a {@link Msg}, asks {@link #check}, and carries out the actions. That keeps every rule unit testable.
 *
 * The engine remembers a short history per user (message times and texts) for the spam and duplicate rules.
 * Calls are synchronized because JDA delivers events from several threads.
 */
public final class AutoModEngine {

    /** What the engine needs to know about one message. */
    public record Msg(String guildId, String userId, String channelId, String content, int mentionCount) { }

    /** One broken rule and a short human reason. */
    public record Violation(Rule rule, String reason) { }

    private static final Pattern INVITE = Pattern.compile(
            "(?i)(?:https?://)?(?:www\\.)?(?:discord(?:app)?\\.com/invite|discord\\.gg|discord\\.me|dsc\\.gg|invite\\.gg)/[a-z0-9-]+");
    private static final Pattern LINK = Pattern.compile("(?i)\\bhttps?://\\S");
    private static final Pattern ZERO_WIDTH = Pattern.compile("[\\u200B-\\u200D\\u2060\\uFEFF]");
    private static final int MAX_USERS_TRACKED = 5000;
    private static final long KEEP_MILLIS = 5 * 60_000L;
    private static final int MIN_DUPLICATE_LENGTH = 4;
    private static final long FRESH_EDIT_MILLIS = 60_000L;

    private record Seen(long at, String text) { }

    private final Map<String, Deque<Seen>> history = new HashMap<>();
    /** One per server: the same message in two servers is no wave. */
    private final Map<String, WaveDetector> waves = new HashMap<>();

    /** Cheap exemption test, so exempt people never even get tracked. */
    public static boolean isExempt(AutoModConfig config, String channelId, Set<String> memberRoleIds, boolean hasStaffPermission) {
        if (hasStaffPermission && !config.checkStaff()) return true;
        if (config.exemptChannelIds().contains(channelId)) return true;
        for (String role : memberRoleIds) {
            if (config.exemptRoleIds().contains(role)) return true;
        }
        return false;
    }

    /** Every rule the message breaks (empty when it is fine). Records the message in the user's history. */
    public synchronized List<Violation> check(AutoModConfig config, Msg msg, long nowMillis) {
        List<Violation> found = new ArrayList<>();
        if (!config.enabled()) return found;

        String text = clean(msg.content());
        String normalized = normalize(text);

        Deque<Seen> seen = remember(msg, normalized, nowMillis);

        if (on(config, Rule.SPAM)) {
            long windowStart = nowMillis - config.spamSeconds() * 1000L;
            long count = seen.stream().filter(s -> s.at() >= windowStart).count();
            if (count >= config.spamMessages()) {
                found.add(new Violation(Rule.SPAM, count + " messages in " + config.spamSeconds() + " seconds"));
            }
        }
        if (on(config, Rule.DUPLICATE) && normalized.length() >= MIN_DUPLICATE_LENGTH) {
            long windowStart = nowMillis - config.duplicateSeconds() * 1000L;
            long count = seen.stream().filter(s -> s.at() >= windowStart && s.text().equals(normalized)).count();
            if (count >= config.duplicateCount()) {
                found.add(new Violation(Rule.DUPLICATE, "the same message " + count + " times"));
            }
        }
        if (on(config, Rule.WAVE)) {
            int people = waves.computeIfAbsent(msg.guildId(), g -> new WaveDetector()).see(text, LINK.matcher(text).find(), msg.userId(), nowMillis / 1000, config.waveSeconds());
            if (people >= config.waveMembers()) found.add(new Violation(Rule.WAVE, "the same message from " + people + " members"));
        }
        addContentViolations(config, msg, text, found);
        return found;
    }

    /**
     * The rules an edited message breaks. An edit is not a new message, so it is not remembered and the
     * spam, duplicate and wave rules do not apply.
     */
    public List<Violation> checkEdit(AutoModConfig config, Msg msg) {
        List<Violation> found = new ArrayList<>();
        if (config.enabled()) addContentViolations(config, msg, clean(msg.content()), found);
        return found;
    }

    /**
     * True if the message's text was edited just now. Discord also reports an update when a message is pinned
     * or a link preview loads, and those must not punish someone for an old message.
     */
    public static boolean isFreshEdit(Long editedAtMillis, long nowMillis) {
        return editedAtMillis != null && nowMillis - editedAtMillis < FRESH_EDIT_MILLIS;
    }

    private static void addContentViolations(AutoModConfig config, Msg msg, String text, List<Violation> found) {
        if (on(config, Rule.INVITES) && INVITE.matcher(text).find()) {
            found.add(new Violation(Rule.INVITES, "a Discord invite link"));
        }
        if (on(config, Rule.LINKS) && LINK.matcher(text).find()) {
            found.add(new Violation(Rule.LINKS, "a link"));
        }
        if (on(config, Rule.MENTIONS) && msg.mentionCount() >= config.maxMentions()) {
            found.add(new Violation(Rule.MENTIONS, msg.mentionCount() + " mentions in one message"));
        }
        if (on(config, Rule.CAPS) && tooMuchCaps(text, config.capsMinLength(), config.capsPercent())) {
            found.add(new Violation(Rule.CAPS, "too many capital letters"));
        }
        if (on(config, Rule.WORDS) && config.wordPattern() != null && config.wordPattern().matcher(text).find()) {
            found.add(new Violation(Rule.WORDS, "a banned word"));
        }
        if (on(config, Rule.REPEAT) && repeats(text, config.repeatCount())) {
            found.add(new Violation(Rule.REPEAT, "repeated characters or words"));
        }
    }

    /** Forget what a user sent (after a punishment, so the same burst is not punished twice). */
    public synchronized void reset(String guildId, String userId) {
        history.remove(guildId + ":" + userId);
    }

    private static boolean on(AutoModConfig config, Rule rule) {
        return config.rule(rule).enabled();
    }

    private Deque<Seen> remember(Msg msg, String normalized, long now) {
        if (history.size() > MAX_USERS_TRACKED) {
            history.values().removeIf(d -> d.isEmpty() || d.peekLast().at() < now - KEEP_MILLIS);
            if (history.size() > MAX_USERS_TRACKED) history.clear();
        }
        Deque<Seen> seen = history.computeIfAbsent(msg.guildId() + ":" + msg.userId(), k -> new ArrayDeque<>());
        while (!seen.isEmpty() && seen.peekFirst().at() < now - KEEP_MILLIS) seen.pollFirst();
        while (seen.size() >= 50) seen.pollFirst();
        seen.addLast(new Seen(now, normalized));
        return seen;
    }

    /** Removes invisible characters people use to sneak past filters. */
    static String clean(String content) {
        if (content == null) return "";
        return ZERO_WIDTH.matcher(Normalizer.normalize(content, Normalizer.Form.NFKC)).replaceAll("");
    }

    static String normalize(String text) {
        return text.toLowerCase(Locale.ROOT).trim().replaceAll("\\s+", " ");
    }

    static boolean tooMuchCaps(String text, int minLetters, int percent) {
        int letters = 0;
        int upper = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!Character.isLetter(c)) continue;
            letters++;
            if (Character.isUpperCase(c)) upper++;
        }
        return letters >= minLetters && upper * 100 >= percent * letters;
    }

    static boolean repeats(String text, int charRun) {
        // The same visible character in a row: "aaaaaaaaaa", "!!!!!!!!!!".
        Matcher chars = Pattern.compile("(\\S)\\1{" + (charRun - 1) + ",}").matcher(text);
        if (chars.find()) return true;
        // The same word in a row: "buy buy buy buy buy".
        int wordRun = Math.max(3, charRun / 2);
        Matcher words = Pattern.compile("(?iu)\\b(\\p{L}[\\p{L}\\p{N}]*)(?:\\s+\\1\\b){" + (wordRun - 1) + ",}").matcher(text);
        return words.find();
    }
}
