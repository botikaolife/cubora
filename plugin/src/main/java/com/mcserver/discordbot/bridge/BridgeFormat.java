package com.mcserver.discordbot.bridge;

/**
 * Pure text formatting for the Minecraft -> Discord side of the bridge, kept
 * free of JDA and Bukkit types so it can be unit tested.
 */
public final class BridgeFormat {

    /** Discord's message limit is 2000; stay well under it after the name and bold markers. */
    private static final int MAX_CHAT_LENGTH = 1800;

    private BridgeFormat() { }

    /** Plain chat line: {@code **Steve** hello}. */
    public static String chat(String playerName, String message) {
        // Escaping can double the length, so the limit applies to the escaped text.
        return "**" + escapeMarkdown(playerName) + "** " + bounded(escapeMarkdown(oneLine(message)));
    }

    /** The words of a chat line alone, for a message that already carries the player's name. */
    public static String message(String message) {
        String text = bounded(escapeMarkdown(oneLine(message)));
        // At the start of a message these would make a quote or a list.
        return text.startsWith(">") || text.startsWith("-") ? "\\" + text : text;
    }

    /** A world's folder name as people would say it: the two other dimensions of a world are named after it. */
    public static String worldName(String folder) {
        if (folder.endsWith("_nether")) return folder.substring(0, folder.length() - 7) + " (Nether)";
        if (folder.endsWith("_the_end")) return folder.substring(0, folder.length() - 8) + " (End)";
        return folder;
    }

    public static String joined(String playerName) {
        return "**" + escapeMarkdown(playerName) + "** joined the game";
    }

    public static String left(String playerName) {
        return "**" + escapeMarkdown(playerName) + "** left the game";
    }

    public static String advancement(String playerName, String title) {
        return "**" + escapeMarkdown(playerName) + "** made the advancement **" + bounded(escapeMarkdown(oneLine(title))) + "**";
    }

    /** A vanilla death message as plain text (colour codes stripped, markdown escaped). */
    public static String death(String plainMessage) {
        return bounded(escapeMarkdown(oneLine(stripLegacyCodes(plainMessage))).trim());
    }

    private static String oneLine(String text) {
        return text.replaceAll("[\\r\\n\\u2028\\u2029]+", " ");
    }

    /** Cuts escaped text without leaving half an escape or half an emoji behind. */
    private static String bounded(String escaped) {
        if (escaped.length() <= MAX_CHAT_LENGTH) return escaped;
        String cut = BridgeInbound.cut(escaped, MAX_CHAT_LENGTH);
        int slashes = 0;
        while (slashes < cut.length() && cut.charAt(cut.length() - 1 - slashes) == '\\') slashes++;
        if (slashes % 2 == 1) cut = cut.substring(0, cut.length() - 1);
        return cut + "…";
    }

    /** Removes section-sign colour/format codes such as {@code §c}. */
    public static String stripLegacyCodes(String input) {
        return input.replaceAll("\u00a7.?", "");
    }

    /**
     * Stops text from triggering Discord markdown (bold, code, spoilers, ...) and
     * defuses {@code @} and {@code #} so nothing pings or turns into a channel link.
     */
    public static String escapeMarkdown(String input) {
        return input
                .replace("\\", "\\\\")
                .replace("*", "\\*")
                .replace("_", "\\_")
                .replace("`", "\\`")
                .replace("[", "\\[")
                .replace("~", "\\~")
                .replace("|", "\\|")
                .replace("@", "@\u200b")
                .replace("#", "#\u200b");
    }
}
