package com.mcserver.discordbot.commands.moderation;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.ModerationUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import com.mcserver.discordbot.commands.CommandContext;

import java.util.List;

public class AnnounceCommand implements BotCommand {

    @Override public String getName() { return "announce"; }
    @Override public String getDescription() { return "Post an announcement embed to a channel"; }
    @Override public String getUsage() { return "!announce #channel <message>"; }
    @Override public String getExample() { return "!announce #announcements Server restarts at 9PM EST"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        Member author = event.getMember();
        if (author == null || !author.hasPermission(Permission.MESSAGE_MANAGE)) {
            event.replyPrivate("You don't have permission to use this command.");
            return;
        }

        List<TextChannel> mentionedChannels = event.getMentionedTextChannels();
        if (mentionedChannels.isEmpty() || args.length < 2) {
            event.replyPrivate("Usage: `!announce #channel <message>`");
            return;
        }

        TextChannel target = mentionedChannels.get(0);
        if (!event.getGuild().getSelfMember().hasPermission(target, Permission.MESSAGE_SEND, Permission.MESSAGE_EMBED_LINKS)) {
            event.replyPrivate("I don't have permission to send messages/embeds in " + target.getAsMention() + ".");
            return;
        }

        // args[0] is the channel mention token itself, so the message is everything after it.
        String message = com.mcserver.discordbot.util.ArgsUtil.joinFrom(args, 1).trim();
        if (message.isEmpty()) {
            event.replyPrivate("Please include a message to announce.");
            return;
        }

        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("📢 Announcement")
                .setDescription(message)
                .setFooter("Posted by " + author.getUser().getName());

        target.sendMessageEmbeds(embed.build()).queue(
                unused -> event.getChannel().sendMessage("Announcement posted in " + target.getAsMention() + ".").queue(),
                error -> ModerationUtil.reportFailure(event, error));
    }
}
