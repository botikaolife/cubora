package com.mcserver.discordbot.commands.utility;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import com.mcserver.discordbot.commands.CommandContext;

public class InviteCommand implements BotCommand {

    @Override public String getName() { return "invite"; }
    @Override public String getDescription() { return "Generate an invite link to this server"; }
    @Override public String getUsage() { return "!invite"; }
    @Override public String getExample() { return "!invite"; }
    @Override public String getCategory() { return "Utility"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        Member author = event.getMember();
        Member self = event.getGuild().getSelfMember();
        if (author == null) return;

        if (!(event.getChannel() instanceof TextChannel channel)) {
            event.replyPrivate("This command can only be used in a server text channel.");
            return;
        }
        if (!self.hasPermission(channel, Permission.CREATE_INSTANT_INVITE)) {
            event.replyPrivate("I don't have permission to create invites in this channel.");
            return;
        }

        channel.createInvite().setMaxAge(86400).setMaxUses(0).queue(invite -> {
            EmbedBuilder embed = EmbedUtil.base().setDescription("Here's an invite (expires in 24h): " + invite.getUrl());
            event.getChannel().sendMessageEmbeds(embed.build()).queue();
        }, error -> event.replyPrivate("Couldn't create an invite: " + error.getMessage()));
    }
}
