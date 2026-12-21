package com.mcserver.discordbot.commands.moderation;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.ModerationUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import com.mcserver.discordbot.commands.CommandContext;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

public class PurgeCommand implements BotCommand {

    // How many recent messages to scan through when filtering by author.
    private static final int SCAN_WINDOW = 200;

    @Override public String getName() { return "purge"; }
    @Override public String getDescription() { return "Delete a specific member's recent messages in this channel"; }
    @Override public String getUsage() { return "!purge @user <amount 1-100>"; }
    @Override public String getExample() { return "!purge @Steve 20"; }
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
        List<User> mentioned = event.getMentionedUsers();
        if (mentioned.isEmpty()) {
            event.replyPrivate("Please mention a member whose messages you want to purge.");
            return;
        }

        int amount;
        try {
            amount = args.length > 1 ? Integer.parseInt(args[1]) : 25;
        } catch (NumberFormatException e) {
            event.replyPrivate("Please provide a number between 1 and 100.");
            return;
        }
        if (amount < 1 || amount > 100) {
            event.replyPrivate("Please provide a number between 1 and 100.");
            return;
        }

        User target = mentioned.get(0);
        Instant cutoff = Instant.now().minus(14, ChronoUnit.DAYS);

        textChannel.getIterableHistory().takeAsync(SCAN_WINDOW).thenAccept(messages -> {
            List<net.dv8tion.jda.api.entities.Message> matches = messages.stream()
                    .filter(m -> m.getAuthor().getId().equals(target.getId()))
                    .filter(m -> m.getTimeCreated().toInstant().isAfter(cutoff))
                    .limit(amount)
                    .collect(Collectors.toList());

            if (matches.isEmpty()) {
                textChannel.sendMessage("Couldn't find any recent (< 14 day old) messages from " + target.getAsMention() + " in the last " + SCAN_WINDOW + " messages.")
                        .queue(sent -> sent.delete().queueAfter(6, TimeUnit.SECONDS));
                return;
            }

            // purgeMessages answers with futures; report the real outcome instead of assuming it worked.
            CompletableFuture.allOf(textChannel.purgeMessages(matches).toArray(new CompletableFuture[0]))
                    .whenComplete((ok, error) -> {
                        if (error != null) {
                            ModerationUtil.reportFailure(event, error);
                            return;
                        }
                        EmbedBuilder embed = EmbedUtil.base().setDescription("Deleted " + matches.size() + " message(s) from " + target.getAsMention() + ".");
                        textChannel.sendMessageEmbeds(embed.build()).queue(sent ->
                                sent.delete().queueAfter(4, TimeUnit.SECONDS));
                    });
        }).exceptionally(error -> {
            ModerationUtil.reportFailure(event, error);
            return null;
        });
    }
}
