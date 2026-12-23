package com.mcserver.discordbot.commands.moderation;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.modcmd.ModHierarchy;
import com.mcserver.discordbot.modcmd.ModReason;
import com.mcserver.discordbot.modcmd.ModTarget;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.ModerationStore;
import com.mcserver.discordbot.util.ModerationUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.UserSnowflake;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class MassbanCommand implements BotCommand {

    // Hard cap so one command call can't fire off hundreds of ban requests / hit rate limits badly.
    private static final int MAX_IDS = ModTarget.MAX_IDS;

    private final ModerationStore moderationStore;

    public MassbanCommand(ModerationStore moderationStore) {
        this.moderationStore = moderationStore;
    }

    @Override public String getName() { return "massban"; }
    @Override public String getDescription() { return "Ban multiple users by ID at once (up to " + MAX_IDS + ")"; }
    @Override public String getUsage() { return "!massban <userId> <userId> ... [reason]"; }
    @Override public String getExample() { return "!massban 123456789012345678 987654321098765432 Raid bots"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        Member author = event.getMember();
        if (author == null || !author.hasPermission(Permission.BAN_MEMBERS)) {
            event.replyPrivate("You don't have permission to use this command.");
            return;
        }

        ModTarget.Ids parsed = ModTarget.ids(args);
        List<String> ids = parsed.ids();
        if (ids.isEmpty()) {
            event.replyPrivate("Please provide one or more numeric user IDs to ban.");
            return;
        }
        if (ids.size() > MAX_IDS) {
            event.replyPrivate("Please ban at most " + MAX_IDS + " users at a time.");
            return;
        }
        if (ids.contains(author.getId()) || ids.contains(event.getJDA().getSelfUser().getId())) {
            event.replyPrivate("You can't include yourself or me in a massban.");
            return;
        }
        String reason = ModerationUtil.reasonOrRefuse(event, args, parsed.reasonStart(), ModReason.AUDIT_MAX);
        if (reason == null) return;

        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger failed = new AtomicInteger();
        AtomicInteger refused = new AtomicInteger();
        AtomicInteger remaining = new AtomicInteger(ids.size());
        Runnable done = () -> {
            if (remaining.decrementAndGet() == 0) report(event, succeeded.get(), failed.get(), refused.get(), ids.size());
        };

        for (String id : ids) {
            // A current member is checked like in /ban; an id that is not in the server is banned directly.
            ModerationUtil.resolveMember(event.getGuild(), id, member -> {
                if (member != null) {
                    ModHierarchy.Denial denial = ModerationUtil.denial(author, member, event.getGuild(), event.getJDA());
                    if (denial != null) {
                        refused.incrementAndGet();
                        done.run();
                        return;
                    }
                }
                event.getGuild().ban(UserSnowflake.fromId(id), 0, TimeUnit.SECONDS).reason(reason).queue(
                        unused -> {
                            moderationStore.addEntry(event.getGuild().getId(), id, "MASSBAN", reason, author.getUser().getName(), author.getId(), null);
                            succeeded.incrementAndGet();
                            done.run();
                        },
                        error -> {
                            failed.incrementAndGet();
                            done.run();
                        });
            }, error -> {
                failed.incrementAndGet();
                done.run();
            });
        }
    }

    private void report(CommandContext event, int succeeded, int failed, int refused, int total) {
        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("Massban Complete")
                .addField("Banned", succeeded + "/" + total, true)
                .addField("Failed", String.valueOf(failed), true);
        if (refused > 0) {
            embed.addField("Not allowed", refused + " (equal or higher role than you or me)", true);
        }
        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }
}
