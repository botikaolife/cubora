package com.mcserver.discordbot.commands.moderation;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.modcmd.ModReason;
import com.mcserver.discordbot.modcmd.ModTarget;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.ModerationStore;
import com.mcserver.discordbot.util.ModerationUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.UserSnowflake;

import java.util.concurrent.TimeUnit;

public class BanCommand implements BotCommand {

    private final ModerationStore moderationStore;

    public BanCommand(ModerationStore moderationStore) {
        this.moderationStore = moderationStore;
    }

    @Override public String getName() { return "ban"; }
    @Override public String getDescription() { return "Ban a member (or a raw user ID, e.g. someone who already left)"; }
    @Override public String getUsage() { return "!ban <@user|userId> [reason]"; }
    @Override public String getExample() { return "!ban @Steve Griefing spawn"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        Member author = event.getMember();
        if (author == null || !author.hasPermission(Permission.BAN_MEMBERS)) {
            event.replyPrivate("You don't have permission to use this command.");
            return;
        }

        // Only the first word names the target (a mention or an id): a mention later in the reason is just text.
        String targetId = ModTarget.first(args);
        if (targetId == null) {
            event.replyPrivate("Please start with a mention or a numeric user ID to ban, e.g. `!ban @user reason`.");
            return;
        }
        String finalReason = ModerationUtil.reasonOrRefuse(event, args, 1, ModReason.AUDIT_MAX);
        if (finalReason == null) return;

        // An id that belongs to a current member gets the same role checks as a mention. Before, typing the id
        // instead of the mention skipped them.
        ModerationUtil.resolveMember(event.getGuild(), targetId, member -> {
            if (member != null && !ModerationUtil.canModerate(event, author, member)) return;
            event.getGuild().ban(UserSnowflake.fromId(targetId), 0, TimeUnit.SECONDS).reason(finalReason).queue(unused -> {
                moderationStore.addEntry(event.getGuild().getId(), targetId, "BAN", finalReason, author.getUser().getName(), author.getId(), null);
                EmbedBuilder embed = EmbedUtil.base()
                        .setTitle("Member Banned")
                        .addField("User", "<@" + targetId + ">", true)
                        .addField("Moderator", author.getAsMention(), true)
                        .addField("Reason", finalReason, false);
                event.getChannel().sendMessageEmbeds(embed.build()).queue();
            }, error -> ModerationUtil.reportFailure(event, error));
        }, error -> ModerationUtil.reportFailure(event, error));
    }
}
