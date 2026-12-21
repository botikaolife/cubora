package com.mcserver.discordbot.commands.moderation;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.ModerationUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import com.mcserver.discordbot.commands.CommandContext;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

public class ClearCommand implements BotCommand {

    @Override public String getName() { return "clear"; }
    @Override public String getDescription() { return "Bulk delete messages in the current channel"; }
    @Override public String getUsage() { return "!clear <amount 1-100>"; }
    @Override public String getExample() { return "!clear 25"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        Member author = event.getMember();
        if (author == null || !author.hasPermission(Permission.MESSAGE_MANAGE)) {
            event.replyPrivate("You don't have permission to use this command.");
            return;
        }

        if (!(event.getChannel() instanceof TextChannel textChannel)) {
            event.replyPrivate("This command can only be used in a server text channel.");
            return;
        }

        if (!event.getGuild().getSelfMember().hasPermission(textChannel, Permission.MESSAGE_MANAGE, Permission.MESSAGE_HISTORY)) {
            event.replyPrivate("I need Manage Messages and Read Message History in this channel.");
            return;
        }
        int amount;
        try {
            amount = Integer.parseInt(args.length > 0 ? args[0] : "");
        } catch (NumberFormatException e) {
            event.replyPrivate("Please provide a number between 1 and 100.");
            return;
        }

        if (amount < 1 || amount > 100) {
            event.replyPrivate("Please provide a number between 1 and 100.");
            return;
        }

        textChannel.getIterableHistory().takeAsync(amount).thenAccept(messages -> {
            // Discord's bulk-delete endpoint rejects any message older than 14 days -
            // the whole batch would fail with no explanation. Split them out and only
            // bulk-delete what's eligible, so the command still does useful work.
            Instant cutoff = Instant.now().minus(14, ChronoUnit.DAYS);
            List<net.dv8tion.jda.api.entities.Message> eligible = messages.stream()
                    .filter(m -> m.getTimeCreated().toInstant().isAfter(cutoff))
                    .collect(Collectors.toList());
            int skipped = messages.size() - eligible.size();

            if (eligible.isEmpty()) {
                textChannel.sendMessage("Those messages are all older than 14 days, so Discord won't let me bulk-delete them.")
                        .queue(sent -> sent.delete().queueAfter(6, TimeUnit.SECONDS));
                return;
            }

            // purgeMessages answers with futures; report the real outcome instead of assuming it worked.
            CompletableFuture.allOf(textChannel.purgeMessages(eligible).toArray(new CompletableFuture[0]))
                    .whenComplete((ok, error) -> {
                        if (error != null) {
                            ModerationUtil.reportFailure(event, error);
                            return;
                        }
                        announce(textChannel, eligible.size(), skipped);
                    });
        }).exceptionally(error -> {
            ModerationUtil.reportFailure(event, error);
            return null;
        });
    }

    private static void announce(TextChannel textChannel, int deleted, int skipped) {
        String text = "Deleted " + deleted + " message(s)."
                + (skipped > 0 ? " (" + skipped + " skipped — older than 14 days)" : "");
        EmbedBuilder embed = EmbedUtil.base().setDescription(text);
        textChannel.sendMessageEmbeds(embed.build()).queue(sent ->
                sent.delete().queueAfter(4, TimeUnit.SECONDS));
    }
}
