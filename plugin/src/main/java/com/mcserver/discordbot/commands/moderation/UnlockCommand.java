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

public class UnlockCommand implements BotCommand {

    private final LockRegistry locks;

    public UnlockCommand(LockRegistry locks) {
        this.locks = locks;
    }

    @Override public String getName() { return "unlock"; }
    @Override public String getDescription() { return "Allow @everyone to send messages in a channel I locked"; }
    @Override public String getUsage() { return "!unlock"; }
    @Override public String getExample() { return "!unlock"; }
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
        switch (LockState.unlock(ModerationUtil.everyoneDenied(textChannel), locks.isMine(guildId, channelId))) {
            case NOT_MINE -> event.replyPrivate("I didn't lock this channel, so I won't open it (it may be read-only on purpose). "
                    + "Change it in the channel's permission settings if you want it open.");
            case NOT_LOCKED -> {
                locks.untrack(guildId, List.of(channelId));
                event.replyPrivate("This channel isn't locked any more.");
            }
            case UNLOCK -> textChannel.upsertPermissionOverride(event.getGuild().getPublicRole())
                    .clear(Permission.MESSAGE_SEND)
                    .queue(unused -> {
                        locks.untrack(guildId, List.of(channelId));
                        EmbedBuilder embed = EmbedUtil.base().setDescription("🔓 This channel is now unlocked.");
                        event.getChannel().sendMessageEmbeds(embed.build()).queue();
                    }, error -> ModerationUtil.reportFailure(event, error));
        }
    }
}
