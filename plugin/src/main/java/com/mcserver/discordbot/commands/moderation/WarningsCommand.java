package com.mcserver.discordbot.commands.moderation;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.modcmd.ModHistoryView;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.ModerationStore;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import com.mcserver.discordbot.commands.CommandContext;

import java.util.List;
import java.util.Map;

public class WarningsCommand implements BotCommand {

    private final ModerationStore moderationStore;

    public WarningsCommand(ModerationStore moderationStore) {
        this.moderationStore = moderationStore;
    }

    @Override public String getName() { return "warnings"; }
    @Override public String getDescription() { return "Check a member's warning history"; }
    @Override public String getUsage() { return "!warnings [@user]"; }
    @Override public String getExample() { return "!warnings @Steve"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        List<Member> mentioned = event.getMentionedMembers();
        Member target = mentioned.isEmpty() ? event.getMember() : mentioned.get(0);
        if (target == null) return;

        Member author = event.getMember();
        boolean viewingSelf = author != null && author.getId().equals(target.getId());
        if (!viewingSelf && (author == null || !author.hasPermission(Permission.MODERATE_MEMBERS))) {
            event.replyPrivate("You need the Timeout Members permission to view another member's warnings.");
            return;
        }

        List<Map<?, ?>> warns = moderationStore.getEntriesByType(event.getGuild().getId(), target.getId(), "WARN");

        EmbedBuilder embed = EmbedUtil.base().setTitle("Warnings for " + target.getUser().getName());
        if (warns.isEmpty()) {
            embed.setDescription("No warnings on record.");
        } else {
            embed.setDescription(ModHistoryView.lines(ModHistoryView.entries(warns), false));
        }

        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }
}
