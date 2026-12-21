package com.mcserver.discordbot.game.mod;

import com.mcserver.discordbot.game.util.Durations;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalLong;

/** The rules of mutes and warnings as pure functions, so they can be unit tested without a server. */
public final class PunishRules {

    /** Length value meaning "permanent". */
    public static final long PERMANENT = -1;
    public static final long MIN_MUTE_SECONDS = 60;
    public static final long MAX_MUTE_SECONDS = 365L * 86_400;
    public static final int MAX_REASON = 200;
    public static final String DEFAULT_REASON = "No reason given";

    private PunishRules() { }

    /** A parsed mute length: {@code seconds} is {@link #PERMANENT} or a value in range, else {@code error} says why. */
    public record Length(long seconds, String error) {
        public boolean ok() { return error == null; }
        public boolean permanent() { return ok() && seconds == PERMANENT; }
    }

    /** A cleaned reason, or {@code error}. */
    public record Reason(String text, String error) {
        public boolean ok() { return error == null; }
    }

    /** The result of reading the words after the player's name in {@code /mute}. */
    public record MuteArgs(long seconds, String reason, String error) {
        public boolean ok() { return error == null; }
    }

    /** Why a punishment is refused before it is issued. */
    public enum Denial {
        NONE, SELF, EXEMPT;

        public String message(String targetName) {
            return switch (this) {
                case SELF -> "You cannot do that to yourself.";
                case EXEMPT -> targetName + " cannot be punished.";
                case NONE -> "";
            };
        }
    }

    private static boolean isPermanentWord(String text) {
        return text.equals("perm") || text.equals("permanent") || text.equals("forever");
    }

    /**
     * True when a word is meant as a length: a number with a unit ({@code 30m}, {@code 12h}, {@code 7d}) or a
     * permanent word. A bare number is not a length, so "5 spam" cannot turn into a 5 second mute by accident.
     */
    public static boolean isLengthToken(String raw) {
        if (raw == null) return false;
        String text = raw.trim().toLowerCase(Locale.ROOT);
        return isPermanentWord(text) || text.matches("\\d{1,9}[smhdw]");
    }

    /** Reads one length word. Permanent words give {@link #PERMANENT}; others must lie in 1 minute to 365 days. */
    public static Length parseLength(String raw) {
        if (!isLengthToken(raw)) {
            return new Length(0, "\"" + (raw == null ? "" : raw.trim()) + "\" is not a length. Use 30m, 12h, 7d or perm.");
        }
        String text = raw.trim().toLowerCase(Locale.ROOT);
        if (isPermanentWord(text)) return new Length(PERMANENT, null);
        OptionalLong seconds = Durations.parseSeconds(text);
        if (seconds.isEmpty()) return new Length(0, "\"" + text + "\" is not a length. Use 30m, 12h, 7d or perm.");
        if (seconds.getAsLong() < MIN_MUTE_SECONDS) return new Length(0, "A mute lasts at least " + Durations.format(MIN_MUTE_SECONDS) + ".");
        if (seconds.getAsLong() > MAX_MUTE_SECONDS) return new Length(0, "A mute lasts at most " + Durations.format(MAX_MUTE_SECONDS) + ". Use perm for no end.");
        return new Length(seconds.getAsLong(), null);
    }

    /**
     * Cleans a reason for storage and chat: control characters and the section sign (which would let a staff member
     * inject colour codes into other players' chat) are removed, runs of spaces collapse, empty becomes the default.
     * A reason over {@link #MAX_REASON} characters is refused, never cut.
     */
    public static Reason cleanReason(String raw) {
        if (raw == null) return new Reason(DEFAULT_REASON, null);
        StringBuilder out = new StringBuilder();
        boolean space = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '§') continue;
            if (Character.isWhitespace(c) || Character.isISOControl(c)) {
                space = out.length() > 0;
                continue;
            }
            if (space) { out.append(' '); space = false; }
            out.append(c);
        }
        String text = out.toString();
        if (text.isEmpty()) return new Reason(DEFAULT_REASON, null);
        if (text.length() > MAX_REASON) {
            return new Reason(null, "The reason is too long (" + text.length() + " of " + MAX_REASON + " characters).");
        }
        return new Reason(text, null);
    }

    /** Joins {@code words} from {@code from} on and cleans them. */
    public static Reason reasonFrom(String[] words, int from) {
        if (words == null || from >= words.length) return cleanReason(null);
        return cleanReason(String.join(" ", java.util.Arrays.copyOfRange(words, from, words.length)));
    }

    /**
     * Reads {@code /mute <player> [length] [reason...]} after the player's name. A first word that is a length is
     * the length; otherwise the whole text is the reason and {@code defaultSeconds} is used.
     */
    public static MuteArgs parseMute(String[] afterPlayer, long defaultSeconds) {
        long seconds = defaultSeconds;
        int reasonFrom = 0;
        if (afterPlayer != null && afterPlayer.length > 0 && isLengthToken(afterPlayer[0])) {
            Length length = parseLength(afterPlayer[0]);
            if (!length.ok()) return new MuteArgs(0, null, length.error());
            seconds = length.seconds();
            reasonFrom = 1;
        }
        Reason reason = reasonFrom(afterPlayer, reasonFrom);
        if (!reason.ok()) return new MuteArgs(0, null, reason.error());
        return new MuteArgs(seconds, reason.text(), null);
    }

    /**
     * The length a {@code /mute} gets when it names none, from the configured minutes: below the minimum becomes
     * the minimum, above the maximum becomes the maximum, so a typo in config.yml never produces an invalid mute.
     */
    public static long defaultSeconds(long configuredMinutes) {
        if (configuredMinutes <= MIN_MUTE_SECONDS / 60) return MIN_MUTE_SECONDS;
        if (configuredMinutes >= MAX_MUTE_SECONDS / 60) return MAX_MUTE_SECONDS;
        return configuredMinutes * 60;
    }

    /** Epoch seconds a mute issued now ends, or null for permanent. */
    public static Long expiresAt(long nowSeconds, long lengthSeconds) {
        return lengthSeconds == PERMANENT ? null : nowSeconds + lengthSeconds;
    }

    /**
     * Seconds left on a punishment: {@link #PERMANENT} for a permanent one, 0 when it no longer counts. Never more
     * than its own length, so a mute stamped in the future (clock moved back) cannot last longer than it was given.
     */
    public static long remaining(Punishment p, long nowSeconds) {
        if (!p.active(nowSeconds)) return 0;
        if (p.expiresAt() == null) return PERMANENT;
        long length = p.expiresAt() - p.createdAt();
        return Math.min(length, Math.max(0, p.expiresAt() - nowSeconds));
    }

    /**
     * The mute that counts for a player: among their active mutes the one that lasts longest (a permanent mute beats
     * any timed one), the newest on a tie. Revoking one mute therefore leaves another in force.
     */
    public static Optional<Punishment> activeMute(List<Punishment> history, long nowSeconds) {
        return history.stream()
                .filter(p -> p.kind() == PunishKind.MUTE && p.active(nowSeconds))
                .max(Comparator.<Punishment>comparingLong(p -> p.expiresAt() == null ? Long.MAX_VALUE : p.expiresAt())
                        .thenComparingLong(Punishment::id));
    }

    /** Warnings that have not been revoked. */
    public static int activeWarnings(List<Punishment> history, long nowSeconds) {
        return (int) history.stream().filter(p -> p.kind() == PunishKind.WARN && p.active(nowSeconds)).count();
    }

    /**
     * Reads a history number as typed in {@code /punishments revoke <id>}: digits only, an optional leading {@code #}
     * (the history lines print {@code #12}), at least 1. Anything else is empty, so a typo never revokes another row.
     */
    public static java.util.OptionalLong parseId(String raw) {
        if (raw == null) return java.util.OptionalLong.empty();
        String text = raw.startsWith("#") ? raw.substring(1) : raw;
        if (text.isEmpty() || text.length() > 18) return java.util.OptionalLong.empty();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') return java.util.OptionalLong.empty();
        }
        long id = Long.parseLong(text);
        return id < 1 ? java.util.OptionalLong.empty() : java.util.OptionalLong.of(id);
    }

    /** Refusal rules for issuing a punishment; {@code exempt} is the target holding the exempt permission. */
    public static Denial deny(boolean self, boolean exempt) {
        if (self) return Denial.SELF;
        if (exempt) return Denial.EXEMPT;
        return Denial.NONE;
    }
}
