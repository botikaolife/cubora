package com.mcserver.discordbot.commands.utility;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.ArgsUtil;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.AfkManager;
import net.dv8tion.jda.api.EmbedBuilder;
import com.mcserver.discordbot.commands.CommandContext;

public class AfkCommand implements BotCommand {

    private final AfkManager afkManager;

    public AfkCommand(AfkManager afkManager) {
        this.afkManager = afkManager;
    }

    @Override public String getName() { return "afk"; }
    @Override public String getDescription() { return "Mark yourself AFK — I'll let anyone who @mentions you know"; }
    @Override public String getUsage() { return "!afk [reason]"; }
    @Override public String getExample() { return "!afk Cooking dinner, back in 20"; }
    @Override public String getCategory() { return "Utility"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        String reason = ArgsUtil.joinFrom(args, 0);
        if (reason.isBlank()) reason = "AFK";

        afkManager.setAfk(event.getGuild().getId(), event.getAuthor().getId(), reason);

        EmbedBuilder embed = EmbedUtil.base().setDescription("💤 " + event.getAuthor().getAsMention() + " is now AFK: " + reason);
        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }
}
