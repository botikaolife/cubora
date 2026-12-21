package com.mcserver.discordbot.commands.fun;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.User;
import com.mcserver.discordbot.commands.CommandContext;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class BattleCommand implements BotCommand {

    @Override public String getName() { return "battle"; }
    @Override public String getDescription() { return "Pit two members against each other for fun"; }
    @Override public String getUsage() { return "!battle @user [@user2]"; }
    @Override public String getExample() { return "!battle @Steve @Alex"; }
    @Override public String getCategory() { return "Fun"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        List<User> mentioned = event.getMentionedUsers();
        if (mentioned.isEmpty()) {
            event.replyPrivate("Please mention at least one member to battle, e.g. `!battle @Alex`.");
            return;
        }

        User a = mentioned.size() >= 2 ? mentioned.get(0) : event.getAuthor();
        User b = mentioned.size() >= 2 ? mentioned.get(1) : mentioned.get(0);

        if (a.getId().equals(b.getId())) {
            event.replyPrivate("They can't battle themselves!");
            return;
        }

        User winner = ThreadLocalRandom.current().nextBoolean() ? a : b;
        User loser = winner.equals(a) ? b : a;

        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("⚔️ " + a.getName() + " vs " + b.getName())
                .setDescription("**" + winner.getName() + "** defeated **" + loser.getName() + "**! 🏆");
        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }
}
