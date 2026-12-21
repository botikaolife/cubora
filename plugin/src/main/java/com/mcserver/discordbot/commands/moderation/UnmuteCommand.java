package com.mcserver.discordbot.commands.moderation;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.ModerationStore;
import com.mcserver.discordbot.util.ModerationUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import com.mcserver.discordbot.commands.CommandContext;

import java.util.List;

public class UnmuteCommand implements BotCommand {

    private final ModerationStore moderationStore;

    public UnmuteCommand(ModerationStore moderationStore) {
        this.moderationStore = moderationStore;
    }

    @Override public String getName() { return "unmute"; }
    @Override public String getDescription() { return "Remove an active timeout from a member"; }
    @Override public String getUsage() { return "!unmute @user"; }
    @Override public String getExample() { return "!unmute @Steve"; }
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
            event.replyPrivate("Please mention a valid member to unmute.");
            return;
        }

        Member target = mentioned.get(0);
        if (!ModerationUtil.canModerate(event, author, target)) return;
        if (!target.isTimedOut()) {
            event.replyPrivate(target.getAsMention() + " isn't currently muted.");
            return;
        }

        target.removeTimeout().queue(unused -> {
            moderationStore.addEntry(event.getGuild().getId(), target.getId(), "UNMUTE", "Timeout removed", author.getUser().getName(), author.getId(), null);
            EmbedBuilder embed = EmbedUtil.base()
                    .setTitle("Member Unmuted")
                    .addField("User", target.getAsMention(), true)
                    .addField("Moderator", author.getAsMention(), true);
            event.getChannel().sendMessageEmbeds(embed.build()).queue();
        }, error -> ModerationUtil.reportFailure(event, error));
    }
}
