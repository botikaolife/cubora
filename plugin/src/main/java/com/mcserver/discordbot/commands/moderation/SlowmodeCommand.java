package com.mcserver.discordbot.commands.moderation;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.ModerationUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import com.mcserver.discordbot.commands.CommandContext;

public class SlowmodeCommand implements BotCommand {

    // Discord's own hard cap on slowmode.
    private static final int MAX_SECONDS = 21600;

    @Override public String getName() { return "slowmode"; }
    @Override public String getDescription() { return "Set slowmode for this channel (0 to disable)"; }
    @Override public String getUsage() { return "!slowmode <seconds 0-21600>"; }
    @Override public String getExample() { return "!slowmode 10"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        Member author = event.getMember();
        if (author == null || !author.hasPermission(Permission.MANAGE_CHANNEL)) {
            event.replyPrivate("You don't have permission to use this command.");
            return;
        }
        if (!(event.getChannel() instanceof TextChannel textChannel)) {
            event.replyPrivate("This command can only be used in a server text channel.");
            return;
        }

        int seconds;
        try {
            seconds = Integer.parseInt(args.length > 0 ? args[0] : "");
        } catch (NumberFormatException e) {
            event.replyPrivate("Please provide a number of seconds between 0 and " + MAX_SECONDS + ".");
            return;
        }
        if (seconds < 0 || seconds > MAX_SECONDS) {
            event.replyPrivate("Please provide a number of seconds between 0 and " + MAX_SECONDS + ".");
            return;
        }

        textChannel.getManager().setSlowmode(seconds).queue(unused -> {
            String text = seconds == 0 ? "Slowmode disabled." : "Slowmode set to " + seconds + " second(s).";
            EmbedBuilder embed = EmbedUtil.base().setDescription(text);
            event.getChannel().sendMessageEmbeds(embed.build()).queue();
        }, error -> ModerationUtil.reportFailure(event, error));
    }
}
