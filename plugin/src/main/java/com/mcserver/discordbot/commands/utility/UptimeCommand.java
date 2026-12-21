package com.mcserver.discordbot.commands.utility;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.TimeUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import com.mcserver.discordbot.commands.CommandContext;

import java.time.Duration;
import java.time.Instant;

public class UptimeCommand implements BotCommand {

    private final Instant startTime;

    public UptimeCommand(Instant startTime) {
        this.startTime = startTime;
    }

    @Override public String getName() { return "uptime"; }
    @Override public String getDescription() { return "Show how long the bot has been running"; }
    @Override public String getUsage() { return "!uptime"; }
    @Override public String getExample() { return "!uptime"; }
    @Override public String getCategory() { return "Utility"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        String uptime = TimeUtil.formatDuration(Duration.between(startTime, Instant.now()));
        EmbedBuilder embed = EmbedUtil.base().setDescription("⏱️ Uptime: **" + uptime + "**");
        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }
}
