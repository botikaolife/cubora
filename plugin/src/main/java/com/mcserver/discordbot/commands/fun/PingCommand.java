package com.mcserver.discordbot.commands.fun;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import com.mcserver.discordbot.commands.CommandContext;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;

public class PingCommand implements BotCommand, SlashCapable {

    @Override public String getName() { return "ping"; }
    @Override public String getDescription() { return "Check the bot's latency"; }
    @Override public String getUsage() { return "!ping"; }
    @Override public String getExample() { return "!ping"; }
    @Override public String getCategory() { return "Fun"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        event.getChannel().sendMessageEmbeds(buildEmbed(event.getJDA().getGatewayPing())).queue();
    }

    @Override
    public CommandData getSlashData() {
        return Commands.slash(getName(), getDescription());
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        event.replyEmbeds(buildEmbed(event.getJDA().getGatewayPing())).queue();
    }

    private net.dv8tion.jda.api.entities.MessageEmbed buildEmbed(long gatewayPing) {
        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("Pong! 🏓")
                .addField("Gateway Latency", gatewayPing + "ms", true);
        return embed.build();
    }
}
