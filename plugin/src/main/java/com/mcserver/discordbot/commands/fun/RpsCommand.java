package com.mcserver.discordbot.commands.fun;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import com.mcserver.discordbot.commands.CommandContext;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

public class RpsCommand implements BotCommand {

    private static final List<String> CHOICES = List.of("rock", "paper", "scissors");

    @Override public String getName() { return "rps"; }
    @Override public String getDescription() { return "Play rock-paper-scissors against the bot"; }
    @Override public String getUsage() { return "!rps <rock|paper|scissors>"; }
    @Override public String getExample() { return "!rps paper"; }
    @Override public String getCategory() { return "Fun"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        if (args.length == 0 || !CHOICES.contains(args[0].toLowerCase(Locale.ROOT))) {
            event.replyPrivate("Please choose `rock`, `paper`, or `scissors` — e.g. `!rps rock`.");
            return;
        }

        String player = args[0].toLowerCase(Locale.ROOT);
        String bot = CHOICES.get(ThreadLocalRandom.current().nextInt(CHOICES.size()));

        String result;
        if (player.equals(bot)) {
            result = "It's a tie!";
        } else if ((player.equals("rock") && bot.equals("scissors"))
                || (player.equals("paper") && bot.equals("rock"))
                || (player.equals("scissors") && bot.equals("paper"))) {
            result = "You win!";
        } else {
            result = "I win!";
        }

        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("Rock Paper Scissors")
                .addField("You", player, true)
                .addField("Me", bot, true)
                .addField("Result", result, false);
        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }
}
