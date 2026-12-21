package com.mcserver.discordbot.commands.fun;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import com.mcserver.discordbot.commands.CommandContext;

import java.util.concurrent.ThreadLocalRandom;

public class DiceCommand implements BotCommand {

    @Override public String getName() { return "dice"; }
    @Override public String getDescription() { return "Roll a dice (default 6 sides)"; }
    @Override public String getUsage() { return "!dice [sides]"; }
    @Override public String getExample() { return "!dice 20"; }
    @Override public String getCategory() { return "Fun"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        int sides = 6;
        if (args.length > 0) {
            try {
                sides = Integer.parseInt(args[0]);
                if (sides < 2) sides = 6;
            } catch (NumberFormatException ignored) {
                // fall back to the default
            }
        }

        int roll = ThreadLocalRandom.current().nextInt(sides) + 1;
        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("🎲 Dice Roll")
                .setDescription("You rolled a **" + roll + "** (d" + sides + ")");
        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }
}
