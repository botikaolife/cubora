package com.mcserver.discordbot.bridge;

import com.mcserver.discordbot.admin.CountdownMath;

/**
 * Text of the "server started" and "server stopped" notices posted to the bridge channel.
 * Pure: no JDA, no Bukkit. Every value is cleaned and bounded, so an odd version string or
 * a negative uptime can never produce a broken or oversized message.
 */
public final class ServerNotice {

    /** Longest version text kept; real ones are about 6 characters. */
    static final int MAX_VERSION = 32;
    /** Most players shown; a larger number is a misread, not a server. */
    static final int MAX_PLAYERS = 100_000;

    private ServerNotice() { }

    /** {@code 1.20.4-R0.1-SNAPSHOT} to {@code 1.20.4}, {@code 26.3.build.277-stable} to {@code 26.3}; null or blank gives an empty string. */
    public static String shortVersion(String bukkitVersion) {
        if (bukkitVersion == null) return "";
        String v = bukkitVersion.trim();
        int dash = v.indexOf('-');
        if (dash > 0) v = v.substring(0, dash);
        int build = v.indexOf(".build.");
        if (build > 0) v = v.substring(0, build);
        return v;
    }

    /** {@code 🟢 **Server started** · Minecraft 1.20.4 · up to 20 players}. Unknown parts are left out. */
    public static String started(String version, int maxPlayers) {
        StringBuilder out = new StringBuilder("\uD83D\uDFE2 **Server started**");
        String v = clean(version);
        if (!v.isEmpty()) out.append(" \u00b7 Minecraft ").append(v);
        if (maxPlayers > 0) {
            int shown = Math.min(maxPlayers, MAX_PLAYERS);
            out.append(" \u00b7 up to ").append(shown).append(shown == 1 ? " player" : " players");
        }
        return out.toString();
    }

    /** {@code 🔴 **Server stopped** · was up for 2h 5m}. A negative uptime reads as 0s. */
    public static String stopped(long uptimeSeconds) {
        return "\uD83D\uDD34 **Server stopped** \u00b7 was up for " + CountdownMath.format(uptimeSeconds);
    }

    /** One line, markdown escaped, cut at {@link #MAX_VERSION} without splitting an escape or an emoji. */
    private static String clean(String text) {
        if (text == null) return "";
        String one = BridgeFormat.escapeMarkdown(BridgeFormat.stripLegacyCodes(text).replaceAll("[\\r\\n\\u2028\\u2029]+", " ").trim());
        if (one.length() <= MAX_VERSION) return one;
        String cut = BridgeInbound.cut(one, MAX_VERSION);
        int slashes = 0;
        while (slashes < cut.length() && cut.charAt(cut.length() - 1 - slashes) == '\\') slashes++;
        if (slashes % 2 == 1) cut = cut.substring(0, cut.length() - 1);
        return cut + "\u2026";
    }
}
