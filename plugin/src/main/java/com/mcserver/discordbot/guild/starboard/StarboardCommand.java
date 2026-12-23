package com.mcserver.discordbot.guild.starboard;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.guild.DiscordAudit;
import com.mcserver.discordbot.guild.GuildConfig;
import com.mcserver.discordbot.guild.GuildModules;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.guild.Staff;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageReaction;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.message.react.GenericMessageReactionEvent;
import net.dv8tion.jda.api.events.message.react.MessageReactionAddEvent;
import net.dv8tion.jda.api.events.message.react.MessageReactionRemoveEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;

import java.util.EnumSet;
import java.util.List;

/**
 * Starboard: when a message gets enough star reactions (not counting its author or bots), a copy goes to the
 * starboard channel, and its star count is kept up to date. Channels can be excluded; age-restricted channels never
 * reach the starboard.
 */
public class StarboardCommand extends ListenerAdapter implements BotCommand, SlashCapable {

    public static final String MODULE = "starboard";

    private final Database db;
    private final GuildConfig config;
    private final GuildModules modules;
    private final DiscordAudit audit;

    public StarboardCommand(Database db, GuildConfig config, GuildModules modules, DiscordAudit audit) {
        this.db = db;
        this.config = config;
        this.modules = modules;
        this.audit = audit;
    }

    @Override public String getName() { return "starboard"; }
    @Override public String getDescription() { return "Set the starboard channel, star threshold, emoji and excluded channels"; }
    @Override public String getUsage() { return "/starboard <setup|exclude|include|status>"; }
    @Override public String getExample() { return "/starboard setup channel:#starboard threshold:5"; }
    @Override public String getCategory() { return "Community"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        event.replyPrivate("Please use the slash command: " + getUsage());
    }

    @Override
    public CommandData getSlashData() {
        OptionData channel = new OptionData(OptionType.CHANNEL, "channel", "The channel", true);
        return Commands.slash("starboard", "Set the starboard channel, star threshold, emoji and excluded channels").addSubcommands(
                new SubcommandData("setup", "Choose the starboard channel and threshold").addOptions(
                        new OptionData(OptionType.CHANNEL, "channel", "The starboard channel", true),
                        new OptionData(OptionType.INTEGER, "threshold", "Stars needed (default 3)", false).setRequiredRange(1, 100),
                        new OptionData(OptionType.STRING, "emoji", "Reaction that counts (default ⭐)", false).setMaxLength(60)),
                new SubcommandData("exclude", "Never star messages from a channel").addOptions(channel),
                new SubcommandData("include", "Allow a previously excluded channel again").addOptions(channel),
                new SubcommandData("status", "Show the starboard settings"));
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = event.getGuild();
        if (guild == null || !Staff.isManager(event.getMember())) {
            Interactions.reply(event, "You need the Manage Server permission to use this command.");
            return;
        }
        String g = guild.getId();
        String sub = event.getSubcommandName() == null ? "status" : event.getSubcommandName();
        var ch = event.getOption("channel", OptionMapping::getAsChannel);
        switch (sub) {
            case "setup" -> {
                if (!(ch instanceof TextChannel t) || !t.canTalk()) {
                    Interactions.reply(event, "Please pick a text channel I can post in.");
                    return;
                }
                config.set(g, StarboardRules.CHANNEL, t.getId());
                Long threshold = event.getOption("threshold", OptionMapping::getAsLong);
                if (threshold != null) config.set(g, StarboardRules.THRESHOLD, String.valueOf(threshold));
                String emoji = event.getOption("emoji", OptionMapping::getAsString);
                if (emoji != null) config.set(g, StarboardRules.EMOJI, emoji.trim());
                audit.record(g, event.getUser().getId(), "starboard.setup", t.getId(), "");
            }
            case "exclude", "include" -> {
                if (ch == null) return;
                List<String> ids = config.ids(g, StarboardRules.EXCLUDED);
                if (sub.equals("exclude") && !ids.contains(ch.getId())) ids.add(ch.getId());
                if (sub.equals("include")) ids.remove(ch.getId());
                config.setIds(g, StarboardRules.EXCLUDED, ids);
                audit.record(g, event.getUser().getId(), "starboard." + sub, ch.getId(), "");
            }
            default -> { }
        }
        String board = config.id(g, StarboardRules.CHANNEL);
        List<String> excluded = config.ids(g, StarboardRules.EXCLUDED);
        Interactions.reply(event, "Starboard: " + (board.isEmpty() ? "not set" : "<#" + board + ">")
                + "\nThreshold: " + threshold(g) + " × " + emoji(g)
                + "\nExcluded: " + (excluded.isEmpty() ? "none" : String.join(", ", excluded.stream().map(i -> "<#" + i + ">").toList())));
    }

    private int threshold(String g) {
        return (int) config.number(g, StarboardRules.THRESHOLD, 3, 1, 100);
    }

    private String emoji(String g) {
        return config.text(g, StarboardRules.EMOJI, StarboardRules.DEFAULT_EMOJI);
    }

    @Override
    public void onMessageReactionAdd(MessageReactionAddEvent event) {
        handle(event);
    }

    @Override
    public void onMessageReactionRemove(MessageReactionRemoveEvent event) {
        handle(event);
    }

    private void handle(GenericMessageReactionEvent event) {
        if (!event.isFromGuild()) return;
        Guild guild = event.getGuild();
        String g = guild.getId();
        if (!modules.isOn(g, MODULE)) return;
        if (!event.getEmoji().getFormatted().equals(emoji(g)) && !event.getEmoji().getName().equals(emoji(g))) return;
        TextChannel board = guild.getTextChannelById(config.id(g, StarboardRules.CHANNEL));
        if (board == null || !board.canTalk()) return;
        if (!(event.getChannel() instanceof TextChannel source)) return;
        if (!StarboardRules.eligibleChannel(source.getId(), board.getId(), config.ids(g, StarboardRules.EXCLUDED), source.isNSFW())) return;
        String messageId = event.getMessageId();
        source.retrieveMessageById(messageId).queue(message -> {
            MessageReaction reaction = message.getReactions().stream()
                    .filter(r -> r.getEmoji().getFormatted().equals(emoji(g)) || r.getEmoji().getName().equals(emoji(g)))
                    .findFirst().orElse(null);
            int raw = reaction == null ? 0 : reaction.getCount();
            if (reaction == null || raw < threshold(g)) {
                update(guild, board, message, StarboardRules.countable(raw, false, 0));
                return;
            }
            reaction.retrieveUsers().takeAsync(200).thenAccept(users -> {
                boolean author = users.stream().anyMatch(u -> u.getId().equals(message.getAuthor().getId()));
                int bots = (int) users.stream().filter(User::isBot).count();
                update(guild, board, message, StarboardRules.countable(users.size(), author, bots));
            });
        }, err -> { });
    }

    private synchronized void update(Guild guild, TextChannel board, Message message, int stars) {
        // A row means the message was posted or is being posted; its star id is set once Discord answers.
        String[] row = db.queryOne("SELECT star_message_id FROM dc_starboard WHERE guild_id = ? AND message_id = ?",
                r -> new String[] {r.getString(1)}, guild.getId(), message.getId());
        boolean posted = row != null;
        String starId = row == null ? null : row[0];
        StarboardRules.Action action = StarboardRules.decide(stars, threshold(guild.getId()), posted);
        if (action == StarboardRules.Action.NONE) return;
        String header = emoji(guild.getId()) + " **" + stars + "** · " + message.getChannel().getAsMention();
        EmbedBuilder embed = EmbedUtil.base().setAuthor(message.getAuthor().getName(), null, message.getAuthor().getEffectiveAvatarUrl())
                .setDescription(message.getContentRaw().isEmpty() ? "*(no text)*" : message.getContentRaw().length() > 3900
                        ? message.getContentRaw().substring(0, 3900) + "..." : message.getContentRaw())
                .addField("Original", "[Jump to message](" + message.getJumpUrl() + ")", false)
                .setTimestamp(message.getTimeCreated());
        message.getAttachments().stream().filter(Message.Attachment::isImage).findFirst().ifPresent(a -> embed.setImage(a.getUrl()));
        if (action == StarboardRules.Action.UPDATE) {
            db.update("UPDATE dc_starboard SET stars = ? WHERE guild_id = ? AND message_id = ?", stars, guild.getId(), message.getId());
            if (starId == null) return;
            board.editMessageById(starId, header).setEmbeds(embed.build()).queue(ok -> { }, err -> { });
            return;
        }
        db.update("INSERT INTO dc_starboard(guild_id, message_id, stars) VALUES (?, ?, ?) ON CONFLICT(guild_id, message_id) DO NOTHING",
                guild.getId(), message.getId(), stars);
        board.sendMessage(header).setEmbeds(embed.build()).setAllowedMentions(EnumSet.noneOf(Message.MentionType.class))
                .queue(posted2 -> db.update("UPDATE dc_starboard SET star_message_id = ? WHERE guild_id = ? AND message_id = ?",
                        posted2.getId(), guild.getId(), message.getId()),
                        err -> db.update("DELETE FROM dc_starboard WHERE guild_id = ? AND message_id = ? AND star_message_id IS NULL",
                                guild.getId(), message.getId()));
    }

}
