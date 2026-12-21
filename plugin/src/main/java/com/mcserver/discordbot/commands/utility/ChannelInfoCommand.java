package com.mcserver.discordbot.commands.utility;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import com.mcserver.discordbot.commands.CommandContext;

import java.time.format.DateTimeFormatter;
import java.util.List;

public class ChannelInfoCommand implements BotCommand {

    @Override public String getName() { return "channelinfo"; }
    @Override public String getDescription() { return "Show details about a text channel"; }
    @Override public String getUsage() { return "!channelinfo [#channel]"; }
    @Override public String getExample() { return "!channelinfo #general"; }
    @Override public String getCategory() { return "Utility"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        List<TextChannel> mentioned = event.getMentionedTextChannels();
        TextChannel channel = !mentioned.isEmpty()
                ? mentioned.get(0)
                : (event.getChannel() instanceof TextChannel tc ? tc : null);

        if (channel == null) {
            event.replyPrivate("This command needs a server text channel.");
            return;
        }

        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("Channel Info — #" + channel.getName())
                .addField("ID", channel.getId(), true)
                .addField("Category", channel.getParentCategory() != null ? channel.getParentCategory().getName() : "None", true)
                .addField("Topic", channel.getTopic() != null && !channel.getTopic().isBlank() ? channel.getTopic() : "None", false)
                .addField("Slowmode", channel.getSlowmode() + "s", true)
                .addField("NSFW", channel.isNSFW() ? "Yes" : "No", true)
                .addField("Position", String.valueOf(channel.getPositionRaw()), true)
                .addField("Created", channel.getTimeCreated().format(DateTimeFormatter.ofPattern("yyyy-MM-dd")), true);

        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }
}
