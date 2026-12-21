package com.mcserver.discordbot.linking;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;

/**
 * Sets a linked member's server nickname to their Minecraft username in every mutual guild
 * the bot can manage. Skipped where the bot lacks MANAGE_NICKNAMES, or the target is the
 * owner or outranks the bot - Discord rejects those and there is nothing to do about it.
 */
public final class NicknameSync {

    private NicknameSync() { }

    public static void syncAll(JDA jda, String discordId, String minecraftName) {
        if (jda == null) return;
        for (Guild guild : jda.getGuilds()) {
            guild.retrieveMemberById(discordId).queue(member -> {
                if (!canRename(guild, member)) return;
                if (minecraftName.equals(member.getNickname())) return;
                member.modifyNickname(minecraftName).queue(ok -> { }, err -> { });
            }, err -> { /* not a member of this guild */ });
        }
    }

    private static boolean canRename(Guild guild, Member member) {
        Member self = guild.getSelfMember();
        if (!self.hasPermission(Permission.NICKNAME_MANAGE)) return false;
        if (guild.getOwnerId().equals(member.getId())) return false;
        return self.canInteract(member);
    }
}
