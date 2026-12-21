package com.mcserver.discordbot.commands.fun;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.User;
import com.mcserver.discordbot.commands.CommandContext;

import java.util.List;

public class ShipCommand implements BotCommand {

    @Override public String getName() { return "ship"; }
    @Override public String getDescription() { return "Calculate compatibility between two members"; }
    @Override public String getUsage() { return "!ship @user1 @user2"; }
    @Override public String getExample() { return "!ship @Steve @Alex"; }
    @Override public String getCategory() { return "Fun"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        List<User> mentioned = event.getMentionedUsers();
        if (mentioned.size() < 2) {
            event.replyPrivate("Please mention two members, e.g. `!ship @Alex @Sam`.");
            return;
        }

        User a = mentioned.get(0);
        User b = mentioned.get(1);

        // Deterministic per-pair "score" so the same two people always get the same result.
        String key = a.getId().compareTo(b.getId()) < 0 ? a.getId() + b.getId() : b.getId() + a.getId();
        int score = Math.floorMod(key.hashCode(), 101);

        String bar = "█".repeat(score / 10) + "░".repeat(10 - score / 10);

        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("💘 " + a.getName() + " + " + b.getName())
                .setDescription(bar + " **" + score + "%**");
        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }
}
