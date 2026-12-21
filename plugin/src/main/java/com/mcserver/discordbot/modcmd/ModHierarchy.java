package com.mcserver.discordbot.modcmd;

/** The "may this moderator act on that member" decision, with no JDA types so every branch is tested. */
public final class ModHierarchy {

    public enum Denial {
        SELF("You can't do that to yourself."),
        BOT("I can't do that to myself."),
        AUTHOR_BELOW("You can't do that to someone with an equal or higher role than you."),
        BOT_BELOW("I can't do that \u2014 my highest role is below theirs (check role hierarchy).");

        private final String message;
        Denial(String message) { this.message = message; }
        public String message() { return message; }
    }

    private ModHierarchy() { }

    /** Same order and texts as the old {@code canModerate}; null means allowed. */
    public static Denial check(boolean self, boolean bot, boolean authorAdmin,
                               boolean authorOutranks, boolean botOutranks) {
        if (self) return Denial.SELF;
        if (bot) return Denial.BOT;
        if (!authorAdmin && !authorOutranks) return Denial.AUTHOR_BELOW;
        if (!botOutranks) return Denial.BOT_BELOW;
        return null;
    }

    /** Why {@code !role} cannot use the matched role(s); null when exactly one usable role matched. */
    public static String roleProblem(String name, int matches, boolean isPublic, boolean managed) {
        if (matches > 1) {
            return matches + " roles are named `" + name + "`. Mention the role (`@role`) so I know which one.";
        }
        if (isPublic) return "@everyone can't be added or removed.";
        if (managed) return "That role is managed by an integration or bot, so it can't be given or taken away by hand.";
        return null;
    }
}
