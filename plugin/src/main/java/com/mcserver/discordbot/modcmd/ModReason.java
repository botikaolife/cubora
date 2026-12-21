package com.mcserver.discordbot.modcmd;

/**
 * Cleans the free-text reason of a moderation command. Discord refuses an audit-log reason over 512
 * characters (the action then fails with a vague "invalid form body"), and an embed field holds 1024,
 * so a reason that is too long is <b>refused with both numbers, never cut</b> (same rule as the support
 * texts): an admin-written reason that loses its end changes its meaning.
 */
public final class ModReason {
    public static final String NONE = "No reason provided";
    /** Discord's limit for the audit-log reason of a ban, kick, timeout, unban. */
    public static final int AUDIT_MAX = 512;
    /** Stored warnings are not sent to the audit log; the old limit is kept (it was a cut, it is now a refusal). */
    public static final int WARN_MAX = 1000;

    /** Exactly one of {@code text} and {@code error} is set. */
    public record Result(String text, String error) {
        public boolean ok() { return error == null; }
    }

    private ModReason() { }

    public static Result clean(String raw, int max) {
        if (max < 1) throw new IllegalArgumentException("max must be at least 1");
        StringBuilder sb = new StringBuilder();
        if (raw != null) {
            for (int i = 0; i < raw.length(); i++) {
                char c = raw.charAt(i);
                sb.append(Character.isISOControl(c) ? ' ' : c);
            }
        }
        String text = sb.toString().replaceAll("\\s+", " ").trim();
        if (text.isEmpty()) return new Result(NONE, null);
        if (text.length() > max) {
            return new Result(null, "That reason is " + text.length() + " characters long; the limit is " + max + ".");
        }
        return new Result(text, null);
    }
}
