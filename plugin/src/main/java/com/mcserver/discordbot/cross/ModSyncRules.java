package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.game.mod.PunishRules;

/** Pure rules of moderation sync. */
public final class ModSyncRules {

    /** Discord's longest timeout. */
    public static final long MAX_TIMEOUT_SECONDS = 28L * 86_400;

    private ModSyncRules() { }

    /** Which kind of copy a Discord action asks for: BAN, UNBAN, MUTE, UNMUTE or null (kicks, warnings, softbans). */
    public static String kindOf(String discordType) {
        return switch (discordType) {
            case "BAN", "MASSBAN" -> "BAN";
            case "UNBAN" -> "UNBAN";
            case "MUTE" -> "MUTE";
            case "UNMUTE" -> "UNMUTE";
            default -> null;
        };
    }

    /** Seconds of Discord timeout for a Minecraft mute: the rest of it, at most 28 days. 0 = already over. */
    public static long timeoutSeconds(Long expiresAt, long now) {
        if (expiresAt == null) return MAX_TIMEOUT_SECONDS;
        return Math.max(0, Math.min(MAX_TIMEOUT_SECONDS, expiresAt - now));
    }

    /** A length Minecraft accepts for a mute that came from Discord. */
    public static long muteSeconds(Long seconds) {
        if (seconds == null) return PunishRules.MIN_MUTE_SECONDS;
        return Math.max(PunishRules.MIN_MUTE_SECONDS, Math.min(PunishRules.MAX_MUTE_SECONDS, seconds));
    }

    /** A reason both sides accept: never blank, at most {@link PunishRules#MAX_REASON} characters. */
    public static String reason(String prefix, String raw) {
        String text = (prefix + (raw == null ? "" : raw)).replaceAll("[\\p{Cntrl}\u00a7]", " ").strip();
        if (text.isEmpty()) text = PunishRules.DEFAULT_REASON;
        return text.length() > PunishRules.MAX_REASON ? text.substring(0, PunishRules.MAX_REASON) : text;
    }
}
