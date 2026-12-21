package com.mcserver.discordbot.commands.moderation;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.ArgsUtil;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.ModerationUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import com.mcserver.discordbot.commands.CommandContext;

import java.util.List;

public class NickCommand implements BotCommand {

    @Override public String getName() { return "nick"; }
    @Override public String getDescription() { return "Change a member's nickname (omit new nickname to reset it)"; }
    @Override public String getUsage() { return "!nick @user [new nickname]"; }
    @Override public String getExample() { return "!nick @Steve Steve_The_Builder"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        Member author = event.getMember();
        if (author == null || !author.hasPermission(Permission.NICKNAME_MANAGE)) {
            event.replyPrivate("You don't have permission to use this command.");
            return;
        }

        List<Member> mentioned = event.getMentionedMembers();
        if (mentioned.isEmpty()) {
            event.replyPrivate("Please mention a valid member.");
            return;
        }

        Member target = mentioned.get(0);
        if (!target.getId().equals(author.getId()) && !ModerationUtil.canModerate(event, author, target)) return;

        String newNick = ArgsUtil.joinFrom(args, 1);
        if (newNick.length() > 32) {
            event.replyPrivate("Nicknames can't be longer than 32 characters.");
            return;
        }

        target.modifyNickname(newNick.isEmpty() ? null : newNick).queue(unused -> {
            String text = newNick.isEmpty()
                    ? "Reset " + target.getAsMention() + "'s nickname."
                    : "Set " + target.getAsMention() + "'s nickname to **" + newNick + "**.";
            EmbedBuilder embed = EmbedUtil.base().setDescription(text);
            event.getChannel().sendMessageEmbeds(embed.build()).queue();
        }, error -> ModerationUtil.reportFailure(event, error));
    }
}
