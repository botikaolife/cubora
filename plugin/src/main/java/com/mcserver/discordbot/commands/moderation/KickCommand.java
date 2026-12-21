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

import java.util.List;

public class KickCommand implements BotCommand {

    private final ModerationStore moderationStore;

    public KickCommand(ModerationStore moderationStore) {
        this.moderationStore = moderationStore;
    }

    @Override public String getName() { return "kick"; }
    @Override public String getDescription() { return "Kick a member from the server"; }
    @Override public String getUsage() { return "!kick @user [reason]"; }
    @Override public String getExample() { return "!kick @Steve Griefing spawn"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        Member author = event.getMember();
        if (author == null || !author.hasPermission(Permission.KICK_MEMBERS)) {
            event.replyPrivate("You don't have permission to use this command.");
            return;
        }

        List<Member> mentioned = event.getMentionedMembers();
        if (mentioned.isEmpty()) {
            event.replyPrivate("Please mention a valid member to kick.");
            return;
        }

        Member target = mentioned.get(0);
        if (!ModerationUtil.canModerate(event, author, target)) return;

        String finalReason = ModerationUtil.reasonOrRefuse(event, args, 1, ModReason.AUDIT_MAX);
        if (finalReason == null) return;

        target.kick().reason(finalReason).queue(unused -> {
            moderationStore.addEntry(event.getGuild().getId(), target.getId(), "KICK", finalReason, author.getUser().getName());
            EmbedBuilder embed = EmbedUtil.base()
                    .setTitle("Member Kicked")
                    .addField("User", target.getAsMention(), true)
                    .addField("Moderator", author.getAsMention(), true)
                    .addField("Reason", finalReason, false);
            event.getChannel().sendMessageEmbeds(embed.build()).queue();
        }, error -> ModerationUtil.reportFailure(event, error));
    }
}
