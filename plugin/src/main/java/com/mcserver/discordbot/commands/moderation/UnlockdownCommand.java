package com.mcserver.discordbot.commands.moderation;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.modcmd.LockRegistry;
import com.mcserver.discordbot.modcmd.LockState;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.ModerationUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public class UnlockdownCommand implements BotCommand {

    private final LockRegistry locks;

    public UnlockdownCommand(LockRegistry locks) {
        this.locks = locks;
    }

    @Override public String getName() { return "unlockdown"; }
    @Override public String getDescription() { return "Unlock the channels that a lockdown or /lock closed"; }
    @Override public String getUsage() { return "!unlockdown"; }
    @Override public String getExample() { return "!unlockdown"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        Member author = event.getMember();
        if (author == null || !author.hasPermission(Permission.ADMINISTRATOR)) {
            event.replyPrivate("You need Administrator to use this command.");
            return;
        }
        String guildId = event.getGuild().getId();
        Role everyone = event.getGuild().getPublicRole();
        List<String> mine = locks.mine(guildId);

        // Open only what this bot locked. A channel that was read-only before (rules, announcements) was never
        // remembered, so it stays read-only; a remembered channel that no longer exists or is no longer
        // locked is simply forgotten.
        List<TextChannel> toOpen = new ArrayList<>();
        List<String> forget = new ArrayList<>(mine);
        for (TextChannel channel : event.getGuild().getTextChannels()) {
            if (!mine.contains(channel.getId())) continue;
            if (LockState.unlock(ModerationUtil.everyoneDenied(channel), true) == LockState.Unlock.UNLOCK) toOpen.add(channel);
            else locks.untrack(guildId, List.of(channel.getId()));
        }
        forget.removeAll(toOpen.stream().map(TextChannel::getId).toList());
        locks.untrack(guildId, forget.stream().filter(id -> event.getGuild().getTextChannelById(id) == null).toList());

        if (toOpen.isEmpty()) {
            summary(event, 0, 0, mine.isEmpty());
            return;
        }
        AtomicInteger remaining = new AtomicInteger(toOpen.size());
        AtomicInteger failed = new AtomicInteger();
        Runnable done = () -> {
            if (remaining.decrementAndGet() == 0) summary(event, toOpen.size() - failed.get(), failed.get(), false);
        };
        for (TextChannel channel : toOpen) {
            channel.upsertPermissionOverride(everyone).clear(Permission.MESSAGE_SEND).queue(
                    unused -> {
                        locks.untrack(guildId, List.of(channel.getId()));
                        done.run();
                    },
                    error -> {
                        failed.incrementAndGet();
                        done.run();
                    });
        }
    }

    private static void summary(CommandContext event, int opened, int failed, boolean nothingRemembered) {
        String text = nothingRemembered
                ? "🔓 Nothing to unlock: I haven't locked any channel here. Read-only channels are never opened by this command."
                : "🔓 Unlocked " + opened + " channel(s) that I had locked."
                + (failed > 0 ? " Failed: " + failed + " (I need Manage Channels in them)." : "")
                + " Channels that were read-only before were left alone.";
        event.getChannel().sendMessageEmbeds(EmbedUtil.base().setDescription(text).build()).queue();
    }
}
