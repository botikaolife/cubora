package com.mcserver.discordbot.commands.utility;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.support.SupportService;
import com.mcserver.discordbot.util.ArgsUtil;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import com.mcserver.discordbot.commands.CommandContext;

import java.util.List;
import java.util.function.Function;

public class ReportCommand implements BotCommand {

    /** guildId -> report channel ID (blank when none is configured). */
    private final Function<String, String> reportChannelId;

    private final SupportService support;

    public ReportCommand(Function<String, String> reportChannelId, SupportService support) {
        this.reportChannelId = reportChannelId;
        this.support = support;
    }

    @Override public String getName() { return "report"; }
    @Override public String getDescription() { return "Privately flag a member or issue to the moderators"; }
    @Override public String getUsage() { return "!report @user <reason>"; }
    @Override public String getExample() { return "!report @Steve Griefing the spawn build"; }
    @Override public String getCategory() { return "Utility"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        List<User> mentioned = event.getMentionedUsers();
        if (mentioned.isEmpty() || args.length < 2) {
            event.replyPrivate("Usage: `!report @user <reason>`");
            return;
        }

        User target = mentioned.get(0);
        String guildId = event.getGuild().getId();
        String userId = event.getAuthor().getId();
        SupportService.Verdict verdict = support.report(guildId, userId, ArgsUtil.joinFrom(args, 1), System.currentTimeMillis());
        if (!verdict.ok()) {
            event.replyPrivate(verdict.error());
            return;
        }
        String reason = verdict.text();

        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("🚩 New Report")
                .addField("Reported user", target.getAsMention(), true)
                .addField("Reported by", event.getAuthor().getAsMention(), true)
                .addField("Reason", reason, false);

        TextChannel destination = null;
        String channelId = reportChannelId.apply(event.getGuild().getId());
        if (channelId != null && !channelId.isBlank()) {
            destination = event.getGuild().getTextChannelById(channelId);
        }

        // Try to delete the original message so the report stays discreet, then confirm via a DM if possible.
        event.deleteInvocation();

        if (destination != null) {
            destination.sendMessageEmbeds(embed.build()).queue(
                    unused -> event.getAuthor().openPrivateChannel().queue(
                            dm -> dm.sendMessage("Your report was sent to the moderators. Thanks for flagging it!").queue(s -> { }, e -> { }),
                            e -> { }),
                    error -> {
                        support.reportFailed(guildId, userId);
                        event.replyPrivate("Couldn't deliver that report: " + error.getMessage());
                    });
        } else {
            // No report channel configured - fall back to posting here.
            event.getChannel().sendMessageEmbeds(embed.build()).queue(ok -> { }, error -> support.reportFailed(guildId, userId));
        }
    }
}
