package com.mcserver.discordbot.commands.fun;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Guild;
import com.mcserver.discordbot.commands.CommandContext;

public class ServerInfoCommand implements BotCommand {

    @Override public String getName() { return "serverinfo"; }
    @Override public String getDescription() { return "Show info about the server"; }
    @Override public String getUsage() { return "!serverinfo"; }
    @Override public String getExample() { return "!serverinfo"; }
    @Override public String getCategory() { return "Fun"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        Guild guild = event.getGuild();

        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("Server Info — " + guild.getName())
                .setThumbnail(guild.getIconUrl())
                .addField("Owner", "<@" + guild.getOwnerId() + ">", true)
                .addField("Members", String.valueOf(guild.getMemberCount()), true)
                .addField("Created", "<t:" + guild.getTimeCreated().toEpochSecond() + ":R>", false)
                .addField("Roles", String.valueOf(guild.getRoles().size()), true)
                .addField("Channels", String.valueOf(guild.getChannels().size()), true);

        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }
}
