package com.mcserver.discordbot.setup;

/**
 * Sorts a failed Discord call into something the build can act on and the admin can read. The codes are the
 * documented Discord JSON error codes; they have not been seen against a live server yet.
 */
public enum FailureKind {
    /** 50013: the bot lacks a permission, or its role sits too low. */
    PERMISSION("I'm missing a permission for this. Give my role the permission and put it above the roles it manages."),
    /** 50001: the bot cannot see the thing it was asked to change. */
    NO_ACCESS("I can't see that channel or category. Check that my role can view it."),
    /** 30005: the server is at Discord's role limit. */
    ROLE_LIMIT("The server is at Discord's limit of 250 roles."),
    /** 30013: the server is at Discord's channel limit (categories count). */
    CHANNEL_LIMIT("The server is at Discord's limit of 500 channels."),
    /** 10003 or 10011: somebody deleted the channel, category or role while the build ran. */
    GONE("It was deleted while the build was running."),
    /** Anything else, including a code we do not know and a failure that carries no code. */
    OTHER("Discord refused the request.");

    private final String hint;

    FailureKind(String hint) {
        this.hint = hint;
    }

    /** One plain sentence for the admin. */
    public String hint() {
        return hint;
    }

    /** True if this failure means roles can no longer be made, so asking again is pointless. */
    public boolean blocksRoles() {
        return this == ROLE_LIMIT;
    }

    /** True if this failure means categories and channels can no longer be made. */
    public boolean blocksChannels() {
        return this == CHANNEL_LIMIT;
    }

    /** The kind for a Discord JSON error code. Zero or an unknown code is {@link #OTHER}. */
    public static FailureKind classify(int code) {
        return switch (code) {
            case 50013 -> PERMISSION;
            case 50001 -> NO_ACCESS;
            case 30005 -> ROLE_LIMIT;
            case 30013 -> CHANNEL_LIMIT;
            case 10003, 10011 -> GONE;
            default -> OTHER;
        };
    }
}
