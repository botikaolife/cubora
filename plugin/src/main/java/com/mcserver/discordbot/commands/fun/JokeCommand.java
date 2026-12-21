package com.mcserver.discordbot.commands.fun;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.RandomContent;
import net.dv8tion.jda.api.EmbedBuilder;
import com.mcserver.discordbot.commands.CommandContext;

public class JokeCommand implements BotCommand {

    @Override public String getName() { return "joke"; }
    @Override public String getDescription() { return "Get a random joke"; }
    @Override public String getUsage() { return "!joke"; }
    @Override public String getExample() { return "!joke"; }
    @Override public String getCategory() { return "Fun"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        EmbedBuilder embed = EmbedUtil.base().setTitle("😂 Joke").setDescription(RandomContent.randomJoke());
        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }
}
