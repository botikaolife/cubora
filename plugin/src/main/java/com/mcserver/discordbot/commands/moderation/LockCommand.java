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
import java.util.List;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;

public class LockCommand implements BotCommand {

    private final LockRegistry locks;

    public LockCommand(LockRegistry locks) {
        this.locks = locks;
    }

    @Override public String getName() { return "lock"; }
    @Override public String getDescription() { return "Prevent @everyone from sending messages in this channel"; }
    @Override public String getUsage() { return "!lock"; }
    @Override public String getExample() { return "!lock"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        Member author = event.getMember();
        if (author == null || !author.hasPermission(Permission.MANAGE_CHANNEL)) {
            event.replyPrivate("You don't have permission to use this command.");
            return;
        }
        if (!(event.getChannel() instanceof TextChannel textChannel)) {
            event.replyPrivate("This command can only be used in a server text channel.");
            return;
        }
        String guildId = event.getGuild().getId();
        String channelId = textChannel.getId();
        switch (LockState.lock(ModerationUtil.everyoneDenied(textChannel), locks.isMine(guildId, channelId))) {
            case ALREADY_LOCKED -> event.replyPrivate("This channel is already locked.");
            case READ_ONLY -> event.replyPrivate("@everyone already can't send messages here (it is read-only), so there is nothing to lock. "
                    + "I won't open it later either.");
            case LOCK -> {
                // Remember it first, so a crash after the lock still leaves a channel that /unlock can open.
                locks.track(guildId, List.of(channelId));
                textChannel.upsertPermissionOverride(event.getGuild().getPublicRole())
                        .deny(Permission.MESSAGE_SEND)
                        .queue(unused -> {
                            EmbedBuilder embed = EmbedUtil.base().setDescription("🔒 This channel is now locked.");
                            event.getChannel().sendMessageEmbeds(embed.build()).queue();
                        }, error -> {
                            locks.untrack(guildId, List.of(channelId));
                            ModerationUtil.reportFailure(event, error);
                        });
            }
        }
    }
}
