package com.mcserver.discordbot.commands.fun;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.User;
import com.mcserver.discordbot.commands.CommandContext;

import java.util.List;

public class AvatarCommand implements BotCommand {

    @Override public String getName() { return "avatar"; }
    @Override public String getDescription() { return "Show a member's avatar"; }
    @Override public String getUsage() { return "!avatar [@user]"; }
    @Override public String getExample() { return "!avatar @Steve"; }
    @Override public String getCategory() { return "Fun"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        List<User> mentioned = event.getMentionedUsers();
        User target = mentioned.isEmpty() ? event.getAuthor() : mentioned.get(0);

        EmbedBuilder embed = EmbedUtil.base()
                .setTitle(target.getName() + "'s Avatar")
                .setImage(target.getEffectiveAvatarUrl() + "?size=512");
        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }
}
