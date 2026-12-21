package com.mcserver.discordbot.modcmd;

/** A sentence for a failed Discord request, instead of "That action failed: 50013: Missing Permissions". */
public final class ModFailure {
    private ModFailure() { }

    public static String describe(int code, String message) {
        switch (code) {
            case 50013: return "I'm missing a permission, or my highest role is below theirs.";
            case 50001: return "I can't see that (missing access).";
            case 10007: return "That member isn't in this server.";
            case 10013: return "Discord doesn't know that user.";
            case 10026: return "That user isn't banned.";
            case 50035: return "Discord refused the request because a value was invalid (a reason over 512 characters is one cause).";
            default: break;
        }
        String text = message == null ? "" : message.replaceAll("\\s+", " ").trim();
        if (text.isEmpty()) return "That action failed and Discord gave no reason.";
        if (text.length() > 200) text = text.substring(0, 199) + "\u2026";
        return "That action failed: " + text;
    }
}
