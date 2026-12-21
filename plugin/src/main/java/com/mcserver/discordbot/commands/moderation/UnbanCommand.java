package com.mcserver.discordbot.commands.moderation;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.modcmd.ModReason;
import com.mcserver.discordbot.util.ModerationUtil;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.ModerationStore;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.UserSnowflake;
import com.mcserver.discordbot.commands.CommandContext;

public class UnbanCommand implements BotCommand {

    private final ModerationStore moderationStore;

    public UnbanCommand(ModerationStore moderationStore) {
        this.moderationStore = moderationStore;
    }

    @Override public String getName() { return "unban"; }
    @Override public String getDescription() { return "Unban a user by their ID"; }
    @Override public String getUsage() { return "!unban <userId> [reason]"; }
    @Override public String getExample() { return "!unban 123456789012345678 Appeal accepted"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        Member author = event.getMember();
        if (author == null || !author.hasPermission(Permission.BAN_MEMBERS)) {
            event.replyPrivate("You don't have permission to use this command.");
            return;
        }

        if (args.length == 0 || !args[0].matches("\\d{15,20}")) {
            event.replyPrivate("Please provide the numeric user ID to unban, e.g. `!unban 123456789012345678`.");
            return;
        }

        String userId = args[0];
        String finalReason = ModerationUtil.reasonOrRefuse(event, args, 1, ModReason.AUDIT_MAX);
        if (finalReason == null) return;

        event.getGuild().unban(UserSnowflake.fromId(userId)).reason(finalReason).queue(unused -> {
            moderationStore.addEntry(event.getGuild().getId(), userId, "UNBAN", finalReason, author.getUser().getName(), author.getId(), null);
            EmbedBuilder embed = EmbedUtil.base()
                    .setTitle("Member Unbanned")
                    .addField("User ID", userId, true)
                    .addField("Moderator", author.getAsMention(), true)
                    .addField("Reason", finalReason, false);
            event.getChannel().sendMessageEmbeds(embed.build()).queue();
        }, error -> ModerationUtil.reportFailure(event, error));
    }
}
