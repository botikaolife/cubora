package com.mcserver.discordbot.commands.fun;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.RandomContent;
import net.dv8tion.jda.api.EmbedBuilder;
import com.mcserver.discordbot.commands.CommandContext;

public class QuoteCommand implements BotCommand {

    @Override public String getName() { return "quote"; }
    @Override public String getDescription() { return "Get a random inspirational quote"; }
    @Override public String getUsage() { return "!quote"; }
    @Override public String getExample() { return "!quote"; }
    @Override public String getCategory() { return "Fun"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        EmbedBuilder embed = EmbedUtil.base().setTitle("💬 Quote").setDescription(RandomContent.randomQuote());
        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }
}
