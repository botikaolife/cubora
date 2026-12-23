package com.mcserver.discordbot.commands.moderation;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.modcmd.ModReason;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.ModerationStore;
import com.mcserver.discordbot.util.ModerationUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import com.mcserver.discordbot.commands.CommandContext;

import java.time.Duration;
import java.util.List;

public class MuteCommand implements BotCommand {

    // Discord's own hard limit on timeouts is 28 days.
    private static final int MAX_MINUTES = 28 * 24 * 60;

    private final ModerationStore moderationStore;

    public MuteCommand(ModerationStore moderationStore) {
        this.moderationStore = moderationStore;
    }

    @Override public String getName() { return "mute"; }
    @Override public String getDescription() { return "Timeout a member for a number of minutes (max 28 days)"; }
    @Override public String getUsage() { return "!mute @user <minutes> [reason]"; }
    @Override public String getExample() { return "!mute @Steve 30 Spamming chat"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        Member author = event.getMember();
        if (author == null || !author.hasPermission(Permission.MODERATE_MEMBERS)) {
            event.replyPrivate("You don't have permission to use this command.");
            return;
        }

        List<Member> mentioned = event.getMentionedMembers();
        if (mentioned.isEmpty()) {
            event.replyPrivate("Please mention a valid member to mute.");
            return;
        }

        if (args.length < 2) {
            event.replyPrivate("Please provide a valid number of minutes, e.g. `!mute @user 10 spamming`");
            return;
        }

        int minutes;
        try {
            minutes = Integer.parseInt(args[1]);
        } catch (NumberFormatException e) {
            event.replyPrivate("Please provide a valid number of minutes, e.g. `!mute @user 10 spamming`");
            return;
        }

        if (minutes <= 0) {
            event.replyPrivate("Minutes must be greater than 0.");
            return;
        }
        if (minutes > MAX_MINUTES) {
            event.replyPrivate("Discord timeouts can't exceed 28 days (" + MAX_MINUTES + " minutes).");
            return;
        }

        Member target = mentioned.get(0);
        if (!ModerationUtil.canModerate(event, author, target)) return;

        String finalReason = ModerationUtil.reasonOrRefuse(event, args, 2, ModReason.AUDIT_MAX);
        if (finalReason == null) return;

        target.timeoutFor(Duration.ofMinutes(minutes)).reason(finalReason).queue(unused -> {
            moderationStore.addEntry(event.getGuild().getId(), target.getId(), "MUTE", finalReason + " (" + minutes + "m)", author.getUser().getName(), author.getId(), minutes * 60L);
            EmbedBuilder embed = EmbedUtil.base()
                    .setTitle("Member Muted")
                    .addField("User", target.getAsMention(), true)
                    .addField("Moderator", author.getAsMention(), true)
                    .addField("Duration", minutes + " minute(s)", true)
                    .addField("Reason", finalReason, false);
            event.getChannel().sendMessageEmbeds(embed.build()).queue();
        }, error -> ModerationUtil.reportFailure(event, error));
    }
}
