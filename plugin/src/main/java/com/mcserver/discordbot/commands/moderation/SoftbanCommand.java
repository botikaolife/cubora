package com.mcserver.discordbot.commands.moderation;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.modcmd.ModReason;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.ModerationStore;
import com.mcserver.discordbot.util.ModerationUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.UserSnowflake;

import java.util.List;
import java.util.concurrent.TimeUnit;

/** Bans and immediately unbans - kicks the member out and wipes their recent messages, without a lasting ban. */
public class SoftbanCommand implements BotCommand {

    private final ModerationStore moderationStore;

    public SoftbanCommand(ModerationStore moderationStore) {
        this.moderationStore = moderationStore;
    }

    @Override public String getName() { return "softban"; }
    @Override public String getDescription() { return "Kick a member and delete their recent messages (ban+unban, not permanent)"; }
    @Override public String getUsage() { return "!softban @user [reason]"; }
    @Override public String getExample() { return "!softban @Steve Clean up their spam"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        Member author = event.getMember();
        if (author == null || !author.hasPermission(Permission.BAN_MEMBERS)) {
            event.replyPrivate("You don't have permission to use this command.");
            return;
        }

        List<Member> mentioned = event.getMentionedMembers();
        if (mentioned.isEmpty()) {
            event.replyPrivate("Please mention a valid member to softban.");
            return;
        }

        Member target = mentioned.get(0);
        if (!ModerationUtil.canModerate(event, author, target)) return;

        String finalReason = ModerationUtil.reasonOrRefuse(event, args, 1, ModReason.AUDIT_MAX);
        if (finalReason == null) return;
        String targetId = target.getId();
        UserSnowflake snowflake = UserSnowflake.fromId(targetId);

        // Ban with a 1-day message purge, then immediately unban.
        event.getGuild().ban(snowflake, 1, TimeUnit.DAYS).reason(finalReason).queue(
                banned -> event.getGuild().unban(snowflake).reason("Softban cleanup").queue(unbanned -> {
                    moderationStore.addEntry(event.getGuild().getId(), targetId, "SOFTBAN", finalReason, author.getUser().getName());
                    EmbedBuilder embed = EmbedUtil.base()
                            .setTitle("Member Softbanned")
                            .addField("User", "<@" + targetId + ">", true)
                            .addField("Moderator", author.getAsMention(), true)
                            .addField("Reason", finalReason, false);
                    event.getChannel().sendMessageEmbeds(embed.build()).queue();
                }, error -> {
                    // The ban went through, so it belongs in the history even though the unban failed.
                    moderationStore.addEntry(event.getGuild().getId(), targetId, "BAN",
                            "Softban, auto-unban failed: " + finalReason, author.getUser().getName());
                    event.replyPrivate("Banned but failed to auto-unban — they are still banned. Run `!unban "
                            + targetId + "` manually. " + com.mcserver.discordbot.modcmd.ModFailure.describe(
                            ModerationUtil.errorCode(error), error.getMessage()));
                }),
                error -> ModerationUtil.reportFailure(event, error));
    }
}
