package com.mcserver.discordbot.community;

import com.mcserver.discordbot.commands.CommandContext;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;

/** The permission gate shared by the community commands: Manage Server (Administrators have it too). */
public final class ManageServerCheck {

    private ManageServerCheck() { }

    /** Replies privately and returns false when the invoker may not configure the server. */
    public static boolean allowed(CommandContext event) {
        Member member = event.getMember();
        if (member == null || event.getGuild() == null || !member.hasPermission(Permission.MANAGE_SERVER)) {
            event.replyPrivate("You need the Manage Server permission to use this command.");
            return false;
        }
        return true;
    }
}
