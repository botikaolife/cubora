package com.mcserver.discordbot.game.chat;

import com.mcserver.discordbot.game.social.SocialRules;

/** Pure chat line building, unit tested without a server. */
public final class ChatFormat {

    public static final String DEFAULT = "&7{rank}&3{team}&f{name}&7: &f{message}";

    private ChatFormat() { }

    /**
     * Fills a format: {@code {name}} (display name), {@code {rank}} (rank name and a space, or nothing),
     * {@code {world}} and {@code {message}}. {@code &} codes in the format become colours; in the message only when
     * {@code messageColours}. A format without {@code {message}} gets it appended, so chat is never swallowed.
     */
    public static String render(String format, String name, String rank, String world, String message, boolean messageColours) {
        return render(format, name, rank, "", world, message, messageColours);
    }

    /** As above, with {@code {team}} (or the older {@code {clan}}): the team tag and a space, or nothing. */
    public static String render(String format, String name, String rank, String clan, String world, String message, boolean messageColours) {
        String f = format == null || format.isBlank() ? DEFAULT : format;
        if (!f.contains("{message}")) f = f + " {message}";
        String body = messageColours ? SocialRules.colour(message) : message.replace('\u00a7', '&');
        String clanText = clan == null || clan.isBlank() ? "" : "[" + clan + "] ";
        String rankText = rank == null || rank.isBlank() ? "" : "[" + rank + "] ";
        // Colours in the format first, so a player's text can never turn into a colour code of the format.
        String coloured = SocialRules.colour(f.replace("{name}", "\u0000N").replace("{rank}", "\u0000R").replace("{team}", "\u0000C").replace("{clan}", "\u0000C")
                .replace("{world}", "\u0000W").replace("{message}", "\u0000M"));
        return coloured.replace("\u0000N", name + "\u00a7r").replace("\u0000R", rankText).replace("\u0000C", clanText)
                .replace("\u0000W", world).replace("\u0000M", body);
    }

    /** True for a message that a player in the local channel sends to everyone (starts with {@code !}). */
    public static boolean shout(String message) {
        return message.length() > 1 && message.charAt(0) == '!';
    }
}
