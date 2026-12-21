package com.mcserver.discordbot.community;

/** Pure rules shared by the community commands and listener. */
public final class CommunityRules {

    /** Discord's limit for the text of one message. */
    public static final int MESSAGE_LIMIT = 2000;

    private CommunityRules() { }

    /**
     * Why the invoker may not have the bot hand out a role, or null if they may. Manage Server alone is not enough:
     * without this, it could be used to give out a role higher than the invoker's own.
     */
    public static String assignProblem(boolean invokerHasManageRoles, boolean invokerRankedAboveRole) {
        if (!invokerHasManageRoles) return "you need the Manage Roles permission yourself";
        if (!invokerRankedAboveRole) return "that role is not below your own highest role";
        return null;
    }

    /** Cuts a reply that Discord would refuse, ending it in "..." and never splitting a surrogate pair. */
    public static String fit(String text) {
        if (text.length() <= MESSAGE_LIMIT) return text;
        int end = MESSAGE_LIMIT - 3;
        if (Character.isHighSurrogate(text.charAt(end - 1))) end--;
        return text.substring(0, end) + "...";
    }
}
