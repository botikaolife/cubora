package com.mcserver.discordbot.commands.fun;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import com.mcserver.discordbot.commands.CommandContext;

import java.util.concurrent.ThreadLocalRandom;

public class CoinflipCommand implements BotCommand {

    @Override public String getName() { return "coinflip"; }
    @Override public String getDescription() { return "Flip a coin"; }
    @Override public String getUsage() { return "!coinflip"; }
    @Override public String getExample() { return "!coinflip"; }
    @Override public String getCategory() { return "Fun"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        String result = ThreadLocalRandom.current().nextBoolean() ? "Heads" : "Tails";
        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("🪙 Coin Flip")
                .setDescription("It's **" + result + "**!");
        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }
}
