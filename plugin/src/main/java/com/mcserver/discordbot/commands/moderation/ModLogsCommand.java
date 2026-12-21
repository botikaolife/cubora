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

public class ModLogsCommand implements BotCommand {

    private final ModerationStore moderationStore;

    public ModLogsCommand(ModerationStore moderationStore) {
        this.moderationStore = moderationStore;
    }

    @Override public String getName() { return "modlogs"; }
    @Override public String getDescription() { return "Show a member's full moderation history (warns, mutes, kicks, bans, ...)"; }
    @Override public String getUsage() { return "!modlogs [@user]"; }
    @Override public String getExample() { return "!modlogs @Steve"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        List<Member> mentioned = event.getMentionedMembers();
        Member target = mentioned.isEmpty() ? event.getMember() : mentioned.get(0);
        if (target == null) return;

        Member author = event.getMember();
        boolean viewingSelf = author != null && author.getId().equals(target.getId());
        if (!viewingSelf && (author == null || !author.hasPermission(Permission.MODERATE_MEMBERS))) {
            event.replyPrivate("You need the Timeout Members permission to view another member's moderation history.");
            return;
        }

        List<Map<?, ?>> entries = moderationStore.getEntries(event.getGuild().getId(), target.getId());

        EmbedBuilder embed = EmbedUtil.base().setTitle("Moderation Log — " + target.getUser().getName());
        if (entries.isEmpty()) {
            embed.setDescription("No moderation actions on record.");
        } else {
            embed.setDescription(ModHistoryView.lines(ModHistoryView.entries(entries), true));
        }

        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }
}
