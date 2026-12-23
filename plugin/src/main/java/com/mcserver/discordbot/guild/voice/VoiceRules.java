package com.mcserver.discordbot.guild.voice;

/** Pure rules for temporary voice rooms. */
public final class VoiceRules {

    public static final String LOBBY = "voice.lobby-channel-id";
    public static final String CATEGORY = "voice.category-id";
    public static final int MAX_NAME = 100;
    public static final int MAX_LIMIT = 99;

    private VoiceRules() { }

    /** The room name: the template with {@code {name}} filled, without line breaks, at most 100 characters. */
    public static String roomName(String template, String memberName) {
        String t = template == null || template.isBlank() ? "{name}'s room" : template;
        String name = memberName == null ? "Room" : memberName.replace('\n', ' ').trim();
        String out = t.replace("{name}", name).replace('\n', ' ').trim();
        if (out.isEmpty()) out = "Room";
        return out.length() > MAX_NAME ? out.substring(0, MAX_NAME) : out;
    }

    /** A user limit Discord accepts (0 = no limit), or -1. */
    public static int limit(long requested) {
        return requested < 0 || requested > MAX_LIMIT ? -1 : (int) requested;
    }

    /** Who may run an owner command: the owner, or staff. */
    public static boolean mayControl(boolean isOwner, boolean isStaff) {
        return isOwner || isStaff;
    }

    /** A room may be claimed when its owner has left it. */
    public static boolean mayClaim(boolean ownerInRoom, boolean claimerInRoom) {
        return !ownerInRoom && claimerInRoom;
    }
}
