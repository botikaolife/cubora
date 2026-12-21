package com.mcserver.discordbot.commands.utility;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.support.SupportService;
import com.mcserver.discordbot.util.ArgsUtil;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import com.mcserver.discordbot.commands.CommandContext;

public class SuggestCommand implements BotCommand {

    private final SupportService support;
    private final com.mcserver.discordbot.guild.suggest.SuggestionStore store;

    public SuggestCommand(SupportService support) {
        this(support, null);
    }

    /** With a store, every suggestion gets a number staff can decide on with {@code /suggestion}. */
    public SuggestCommand(SupportService support, com.mcserver.discordbot.guild.suggest.SuggestionStore store) {
        this.support = support;
        this.store = store;
    }

    @Override public String getName() { return "suggest"; }
    @Override public String getDescription() { return "Post a suggestion for the community to vote on"; }
    @Override public String getUsage() { return "!suggest <your idea>"; }
    @Override public String getExample() { return "!suggest Add a /back command"; }
    @Override public String getCategory() { return "Utility"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        String guildId = event.getGuild().getId();
        String userId = event.getAuthor().getId();
        SupportService.Verdict verdict = support.suggest(guildId, userId, ArgsUtil.joinFrom(args, 0), System.currentTimeMillis());
        if (!verdict.ok()) {
            event.replyPrivate(verdict.error());
            return;
        }

        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("\uD83D\uDCA1 New Suggestion")
                .setDescription(verdict.text())
                .setFooter("Suggested by " + event.getAuthor().getName());

        // The configured suggestion channel, else the channel the command was used in.
        String channelId = support.settings().suggestionChannelId(guildId);
        TextChannel configured = channelId.isEmpty() ? null : event.getGuild().getTextChannelById(channelId);

        event.deleteInvocation();
        var send = configured != null ? configured.sendMessageEmbeds(embed.build()) : event.getChannel().sendMessageEmbeds(embed.build());
        send.queue(message -> {
            if (store != null) {
                long number = store.create(guildId, message.getChannel().getId(), message.getId(), userId, verdict.text());
                message.editMessageEmbeds(embed.setFooter("Suggestion #" + number + " · by " + event.getAuthor().getName()).build())
                        .queue(ok -> { }, err -> { });
            }
            message.addReaction(Emoji.fromUnicode("\uD83D\uDC4D")).queue();
            message.addReaction(Emoji.fromUnicode("\uD83D\uDC4E")).queue();
            if (configured != null) event.getAuthor().openPrivateChannel().queue(
                    dm -> dm.sendMessage("Your suggestion was posted in " + configured.getAsMention() + ".").queue(ok -> { }, e -> { }),
                    e -> { });
        }, error -> {
            support.suggestionFailed(guildId, userId);
            event.replyPrivate("Couldn't post that suggestion: " + error.getMessage());
        });
    }
}
