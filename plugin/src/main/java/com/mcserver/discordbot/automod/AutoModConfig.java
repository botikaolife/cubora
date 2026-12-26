package com.mcserver.discordbot.automod;

import java.util.Arrays;
import java.util.stream.Collectors;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * One server's automod settings: the master switch, every rule, thresholds, banned words and exemptions.
 * Immutable; built from stored key/values by {@link #from} so a bad value falls back to its default
 * instead of breaking the bot.
 */
public record AutoModConfig(
        boolean enabled,
        Map<Rule, RuleSetting> rules,
        Set<String> bannedWords,
        Set<String> exemptRoleIds,
        Set<String> exemptChannelIds,
        String logChannelId,
        int spamMessages, int spamSeconds,
        int duplicateCount, int duplicateSeconds,
        int maxMentions,
        int capsPercent, int capsMinLength,
        int repeatCount,
        int waveMembers, int waveSeconds,
        int timeoutMinutes,
        boolean checkStaff,
        Pattern wordPattern) {

    public record RuleSetting(boolean enabled, Set<Action> actions) { }

    /** A numeric threshold: its settings key, default and allowed range. */
    public enum Threshold {
        SPAM_MESSAGES("spam-messages", 5, 2, 30),
        SPAM_SECONDS("spam-seconds", 5, 1, 60),
        DUPLICATE_COUNT("duplicate-count", 3, 2, 10),
        DUPLICATE_SECONDS("duplicate-seconds", 30, 5, 300),
        MENTIONS_MAX("mentions-max", 5, 2, 50),
        CAPS_PERCENT("caps-percent", 70, 50, 100),
        CAPS_MIN_LENGTH("caps-min-length", 15, 5, 200),
        REPEAT_COUNT("repeat-count", 10, 4, 50),
        WAVE_MEMBERS("wave-members", 3, 2, 50),
        WAVE_SECONDS("wave-seconds", 30, 5, 600),
        TIMEOUT_MINUTES("timeout-minutes", 10, 1, 40320);

        public final String key;
        public final int def;
        public final int min;
        public final int max;

        Threshold(String key, int def, int min, int max) {
            this.key = key;
            this.def = def;
            this.min = min;
            this.max = max;
        }

        public static java.util.Optional<Threshold> byKey(String key) {
            if (key == null) return java.util.Optional.empty();
            for (Threshold n : values()) {
                if (n.key.equalsIgnoreCase(key.trim())) return java.util.Optional.of(n);
            }
            return java.util.Optional.empty();
        }
    }

    /** What a rule does until an admin changes it. Caps, waves and links are off by default: they also catch people who mean no harm. */
    public static RuleSetting defaultSetting(Rule rule) {
        return switch (rule) {
            case SPAM -> new RuleSetting(true, Set.of(Action.DELETE, Action.WARN, Action.LOG));
            case DUPLICATE, REPEAT -> new RuleSetting(true, Set.of(Action.DELETE, Action.LOG));
            case INVITES, MENTIONS -> new RuleSetting(true, Set.of(Action.DELETE, Action.WARN, Action.LOG));
            case WORDS -> new RuleSetting(true, Set.of(Action.DELETE, Action.WARN, Action.LOG));
            case CAPS, WAVE, LINKS -> new RuleSetting(false, Set.of(Action.DELETE, Action.LOG));
        };
    }

    public static final String K_ENABLED = "automod.enabled";
    public static final String K_WORDS = "automod.words";
    public static final String K_CHECK_STAFF = "automod.check-staff";
    /** The banned words until an admin changes the list. Without them the words rule would catch nothing. */
    public static final java.util.List<String> DEFAULT_WORDS = java.util.List.of("fuck", "fucking", "fucker", "motherfucker", "shit",
            "bullshit", "bitch", "asshole", "bastard", "cunt", "dickhead", "whore", "slut", "nigger", "nigga", "faggot", "retard");
    public static final String K_EXEMPT_ROLES = "automod.exempt-roles";
    public static final String K_EXEMPT_CHANNELS = "automod.exempt-channels";
    public static final String K_LOG_CHANNEL = "automod.log-channel-id";

    public static String ruleEnabledKey(Rule rule) { return "automod.rule." + rule.key() + ".enabled"; }

    public static String ruleActionsKey(Rule rule) { return "automod.rule." + rule.key() + ".actions"; }

    public static String numberKey(Threshold number) { return "automod.value." + number.key; }

    /** Builds the config from stored values. {@code get} returns null for a key that was never set. */
    public static AutoModConfig from(Function<String, String> get) {
        Map<Rule, RuleSetting> rules = new EnumMap<>(Rule.class);
        for (Rule rule : Rule.values()) {
            RuleSetting def = defaultSetting(rule);
            String enabled = get.apply(ruleEnabledKey(rule));
            Set<Action> actions = def.actions();
            String chosen = get.apply(ruleActionsKey(rule));
            if (chosen != null) {
                Set<Action> parsed = Action.parseList(chosen);
                if (parsed != null) actions = parsed;
            }
            rules.put(rule, new RuleSetting(enabled == null ? def.enabled() : enabled.equalsIgnoreCase("true"), actions));
        }
        Set<String> words = new LinkedHashSet<>();
        String stored = get.apply(K_WORDS);
        for (String word : stored == null ? DEFAULT_WORDS : split(stored)) words.add(word.toLowerCase(Locale.ROOT));

        int repeat = number(get, Threshold.REPEAT_COUNT);
        return new AutoModConfig(
                // On until somebody switches it off: the module switch already says whether AutoMod is wanted at all.
                !"false".equalsIgnoreCase(get.apply(K_ENABLED)),
                Map.copyOf(rules),
                Set.copyOf(words),
                Set.copyOf(new LinkedHashSet<>(split(get.apply(K_EXEMPT_ROLES)))),
                Set.copyOf(new LinkedHashSet<>(split(get.apply(K_EXEMPT_CHANNELS)))),
                orEmpty(get.apply(K_LOG_CHANNEL)),
                number(get, Threshold.SPAM_MESSAGES), number(get, Threshold.SPAM_SECONDS),
                number(get, Threshold.DUPLICATE_COUNT), number(get, Threshold.DUPLICATE_SECONDS),
                number(get, Threshold.MENTIONS_MAX),
                number(get, Threshold.CAPS_PERCENT), number(get, Threshold.CAPS_MIN_LENGTH),
                repeat,
                number(get, Threshold.WAVE_MEMBERS), number(get, Threshold.WAVE_SECONDS),
                number(get, Threshold.TIMEOUT_MINUTES),
                "true".equalsIgnoreCase(get.apply(K_CHECK_STAFF)),
                compileWords(words));
    }

    /** All defaults. */
    public static AutoModConfig defaults() {
        return from(key -> null);
    }

    public RuleSetting rule(Rule rule) {
        return rules.get(rule);
    }

    public int value(Threshold number) {
        return switch (number) {
            case SPAM_MESSAGES -> spamMessages;
            case SPAM_SECONDS -> spamSeconds;
            case DUPLICATE_COUNT -> duplicateCount;
            case DUPLICATE_SECONDS -> duplicateSeconds;
            case MENTIONS_MAX -> maxMentions;
            case CAPS_PERCENT -> capsPercent;
            case CAPS_MIN_LENGTH -> capsMinLength;
            case REPEAT_COUNT -> repeatCount;
            case WAVE_MEMBERS -> waveMembers;
            case WAVE_SECONDS -> waveSeconds;
            case TIMEOUT_MINUTES -> timeoutMinutes;
        };
    }

    private static int number(Function<String, String> get, Threshold n) {
        String stored = get.apply(numberKey(n));
        if (stored == null) return n.def;
        try {
            int value = Integer.parseInt(stored.trim());
            return value < n.min || value > n.max ? n.def : value;
        } catch (NumberFormatException e) {
            return n.def;
        }
    }

    private static String orEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private static java.util.List<String> split(String stored) {
        java.util.List<String> parts = new java.util.ArrayList<>();
        if (stored == null) return parts;
        for (String part : stored.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) parts.add(trimmed);
        }
        return parts;
    }

    /** One alternation for the whole list, matched on word boundaries so "class" never trips on "ass". Null when the list is empty. */
    private static Pattern compileWords(Set<String> words) {
        if (words.isEmpty()) return null;
        StringBuilder regex = new StringBuilder("(?<![\\p{L}\\p{N}])(?:");
        boolean first = true;
        for (String word : words) {
            // Cleaned the same way as messages are, and any run of spaces or line breaks separates a phrase.
            String cleaned = AutoModEngine.clean(word).trim();
            if (cleaned.isEmpty()) continue;
            if (!first) regex.append('|');
            regex.append(Arrays.stream(cleaned.split("\\s+")).map(Pattern::quote).collect(Collectors.joining("\\s+")));
            first = false;
        }
        if (first) return null;
        regex.append(")(?![\\p{L}\\p{N}])");
        return Pattern.compile(regex.toString(), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }
}
