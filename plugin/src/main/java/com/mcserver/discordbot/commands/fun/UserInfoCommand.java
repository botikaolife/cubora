package com.mcserver.discordbot.commands.fun;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Member;
import com.mcserver.discordbot.commands.CommandContext;

import java.util.List;
import java.util.stream.Collectors;

public class UserInfoCommand implements BotCommand {

    @Override public String getName() { return "userinfo"; }
    @Override public String getDescription() { return "Show info about a member"; }
    @Override public String getUsage() { return "!userinfo [@user]"; }
    @Override public String getExample() { return "!userinfo @Steve"; }
    @Override public String getCategory() { return "Fun"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        List<Member> mentioned = event.getMentionedMembers();
        Member target = mentioned.isEmpty() ? event.getMember() : mentioned.get(0);
        if (target == null) return;

        String roles = target.getRoles().stream()
                .map(r -> r.getAsMention())
                .collect(Collectors.joining(", "));
        if (roles.isEmpty()) roles = "None";
        roles = com.mcserver.discordbot.util.ModerationUtil.truncate(roles, 1000);

        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("User Info — " + target.getUser().getName())
                .setThumbnail(target.getUser().getEffectiveAvatarUrl())
                .addField("ID", target.getId(), true)
                .addField("Nickname", target.getNickname() == null ? "None" : target.getNickname(), true)
                .addField("Joined Server", "<t:" + target.getTimeJoined().toEpochSecond() + ":R>", false)
                .addField("Account Created", "<t:" + target.getUser().getTimeCreated().toEpochSecond() + ":R>", false)
                .addField("Roles", roles, false);

        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }
}
