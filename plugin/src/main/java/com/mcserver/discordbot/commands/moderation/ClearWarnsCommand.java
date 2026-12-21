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

public class ClearWarnsCommand implements BotCommand {

    private final ModerationStore moderationStore;

    public ClearWarnsCommand(ModerationStore moderationStore) {
        this.moderationStore = moderationStore;
    }

    @Override public String getName() { return "clearwarns"; }
    @Override public String getDescription() { return "Clear all warnings for a member"; }
    @Override public String getUsage() { return "!clearwarns @user"; }
    @Override public String getExample() { return "!clearwarns @Steve"; }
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
            event.replyPrivate("Please mention a valid member to clear warnings for.");
            return;
        }

        Member target = mentioned.get(0);
        // Same rules as the other actions: nobody clears their own record, or that of a higher role.
        if (!ModerationUtil.canModerate(event, author, target)) return;
        int removed = moderationStore.clearEntriesByType(event.getGuild().getId(), target.getId(), "WARN");
        // The warnings stay in the database as revoked rows; this entry records who cleared them.
        if (removed > 0) {
            moderationStore.addEntry(event.getGuild().getId(), target.getId(), "CLEARWARNS",
                    "Cleared " + removed + " warning(s)", author.getUser().getName());
        }

        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("Warnings Cleared")
                .addField("User", target.getAsMention(), true)
                .addField("Moderator", author.getAsMention(), true)
                .addField("Removed", String.valueOf(removed), true);
        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }
}
