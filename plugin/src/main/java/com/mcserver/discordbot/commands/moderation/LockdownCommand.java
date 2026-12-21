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
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

public class LockdownCommand implements BotCommand {

    private final LockRegistry locks;

    public LockdownCommand(LockRegistry locks) {
        this.locks = locks;
    }

    @Override public String getName() { return "lockdown"; }
    @Override public String getDescription() { return "Lock every text channel in the server at once"; }
    @Override public String getUsage() { return "!lockdown"; }
    @Override public String getExample() { return "!lockdown"; }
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

        // Only channels @everyone can still write in are locked. A read-only channel stays as it is and is
        // not remembered, so /unlockdown can never open it.
        List<TextChannel> toLock = new ArrayList<>();
        int already = 0;
        int readOnly = 0;
        for (TextChannel channel : event.getGuild().getTextChannels()) {
            switch (LockState.lock(ModerationUtil.everyoneDenied(channel), mine.contains(channel.getId()))) {
                case LOCK -> toLock.add(channel);
                case ALREADY_LOCKED -> already++;
                case READ_ONLY -> readOnly++;
            }
        }
        final int alreadyLocked = already;
        final int readOnlyCount = readOnly;
        locks.track(guildId, toLock.stream().map(TextChannel::getId).toList());
        if (toLock.isEmpty()) {
            summary(event, 0, 0, alreadyLocked, readOnlyCount);
            return;
        }

        AtomicInteger remaining = new AtomicInteger(toLock.size());
        Queue<String> failedIds = new ConcurrentLinkedQueue<>();
        Runnable done = () -> {
            if (remaining.decrementAndGet() != 0) return;
            locks.untrack(guildId, new ArrayList<>(failedIds));
            summary(event, toLock.size() - failedIds.size(), failedIds.size(), alreadyLocked, readOnlyCount);
        };
        for (TextChannel channel : toLock) {
            channel.upsertPermissionOverride(everyone).deny(Permission.MESSAGE_SEND).queue(
                    unused -> done.run(),
                    error -> {
                        failedIds.add(channel.getId());
                        done.run();
                    });
        }
    }

    private static void summary(CommandContext event, int locked, int failed, int already, int readOnly) {
        StringBuilder sb = new StringBuilder("🔒 Server-wide lockdown: locked " + locked + " channel(s).");
        if (already > 0) sb.append(" Already locked: ").append(already).append('.');
        if (readOnly > 0) sb.append(" Left alone (read-only): ").append(readOnly).append('.');
        if (failed > 0) sb.append(" Failed: ").append(failed).append(" (I need Manage Channels in them).");
        event.getChannel().sendMessageEmbeds(EmbedUtil.base().setDescription(sb.toString()).build()).queue();
    }
}
