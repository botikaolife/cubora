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

import java.util.List;
import java.util.Map;

public class WarnCommand implements BotCommand {

    private final ModerationStore moderationStore;

    public WarnCommand(ModerationStore moderationStore) {
        this.moderationStore = moderationStore;
    }

    @Override public String getName() { return "warn"; }
    @Override public String getDescription() { return "Warn a member (saved persistently)"; }
    @Override public String getUsage() { return "!warn @user [reason]"; }
    @Override public String getExample() { return "!warn @Steve Please stop spamming"; }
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
            event.replyPrivate("Please mention a valid member to warn.");
            return;
        }

        Member target = mentioned.get(0);
        if (!ModerationUtil.canModerate(event, author, target)) return;

        String reason = ModerationUtil.reasonOrRefuse(event, args, 1, ModReason.WARN_MAX);
        if (reason == null) return;

        List<Map<?, ?>> all = moderationStore.addEntry(
                event.getGuild().getId(), target.getId(), "WARN", reason, author.getUser().getName());
        long warnCount = all.stream().filter(m -> "WARN".equalsIgnoreCase(String.valueOf(m.get("type")))).count();

        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("Member Warned")
                .addField("User", target.getAsMention(), true)
                .addField("Moderator", author.getAsMention(), true)
                .addField("Reason", reason, false)
                .addField("Total Warnings", String.valueOf(warnCount), false);

        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }
}
