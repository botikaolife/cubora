package com.mcserver.discordbot.guild.logs;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.guild.DiscordAudit;
import com.mcserver.discordbot.guild.GuildConfig;
import com.mcserver.discordbot.guild.GuildModules;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.guild.Staff;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.channel.ChannelCreateEvent;
import net.dv8tion.jda.api.events.channel.ChannelDeleteEvent;
import net.dv8tion.jda.api.events.guild.GuildBanEvent;
import net.dv8tion.jda.api.events.guild.GuildUnbanEvent;
import net.dv8tion.jda.api.events.guild.member.GuildMemberJoinEvent;
import net.dv8tion.jda.api.events.guild.member.GuildMemberRemoveEvent;
import net.dv8tion.jda.api.events.guild.member.GuildMemberRoleAddEvent;
import net.dv8tion.jda.api.events.guild.member.GuildMemberRoleRemoveEvent;
import net.dv8tion.jda.api.events.guild.member.update.GuildMemberUpdateNicknameEvent;
import net.dv8tion.jda.api.events.guild.voice.GuildVoiceUpdateEvent;
import net.dv8tion.jda.api.events.channel.update.ChannelUpdateNameEvent;
import net.dv8tion.jda.api.events.guild.member.update.GuildMemberUpdateTimeOutEvent;
import net.dv8tion.jda.api.events.guild.update.GuildUpdateNameEvent;
import net.dv8tion.jda.api.events.role.RoleCreateEvent;
import net.dv8tion.jda.api.events.role.RoleDeleteEvent;
import net.dv8tion.jda.api.events.role.update.RoleUpdateNameEvent;
import net.dv8tion.jda.api.events.role.update.RoleUpdatePermissionsEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.message.MessageDeleteEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.events.message.MessageUpdateEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;

import java.awt.Color;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Server logs: deleted and edited messages, joins and leaves, nickname and role changes, channels, voice, bans and
 * staff actions taken through the bot, each switchable per server, all posted to one log channel. Messages in the
 * log channel itself are never logged, and nothing is posted with pings.
 */
public class LogsCommand extends ListenerAdapter implements BotCommand, SlashCapable {

    public static final String MODULE = "logs";
    public static final String CHANNEL = "logs.channel-id";
    public static final String CONSOLE = "logs.console";
    private static final Color RED = new Color(0xe7, 0x4c, 0x3c);
    private static final Color ORANGE = new Color(0xe6, 0x7e, 0x22);
    private static final Color GREEN = new Color(0x2e, 0xcc, 0x71);

    private final GuildConfig config;
    private final GuildModules modules;
    private final DiscordAudit audit;
    private final Consumer<String> console;
    private final MessageCache cache = new MessageCache(5000);

    /** @param console gets every entry as one line, for the console of the Minecraft server */
    public LogsCommand(GuildConfig config, GuildModules modules, DiscordAudit audit, Consumer<String> console) {
        this.console = console;
        this.config = config;
        this.modules = modules;
        this.audit = audit;
    }

    @Override public String getName() { return "logs"; }
    @Override public String getDescription() { return "Choose the log channel and which server events are logged"; }
    @Override public String getUsage() { return "/logs <channel|toggle|status>"; }
    @Override public String getExample() { return "/logs toggle type:voice on:false"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        event.replyPrivate("Please use the slash command: " + getUsage());
    }

    @Override
    public CommandData getSlashData() {
        OptionData type = new OptionData(OptionType.STRING, "type", "Which log", true);
        for (LogType t : LogType.values()) type.addChoice(t.key(), t.key());
        return Commands.slash("logs", "Choose the log channel and which server events are logged").addSubcommands(
                new SubcommandData("channel", "Set the log channel (leave out to stop logging)").addOptions(
                        new OptionData(OptionType.CHANNEL, "channel", "The log channel", false)),
                new SubcommandData("toggle", "Switch one kind of log on or off").addOptions(type,
                        new OptionData(OptionType.BOOLEAN, "on", "On or off", true)),
                new SubcommandData("status", "Show what is logged and where"));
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
        if (sub.equals("channel")) {
            var ch = event.getOption("channel", OptionMapping::getAsChannel);
            if (ch != null && !(ch instanceof TextChannel t && t.canTalk())) {
                Interactions.reply(event, "Please pick a text channel I can post in.");
                return;
            }
            config.set(g, CHANNEL, ch == null ? "" : ch.getId());
            audit.record(g, event.getUser().getId(), "logs.channel", ch == null ? "" : ch.getId(), "");
        } else if (sub.equals("toggle")) {
            LogType t = LogType.byKey(event.getOption("type", OptionMapping::getAsString)).orElse(null);
            if (t == null) {
                Interactions.reply(event, "Please pick a log type from the list.");
                return;
            }
            boolean on = Boolean.TRUE.equals(event.getOption("on", OptionMapping::getAsBoolean));
            config.setFlag(g, t.settingKey(), on);
            audit.record(g, event.getUser().getId(), "logs.toggle", t.key(), on ? "on" : "off");
        }
        StringBuilder sb = new StringBuilder();
        String ch = config.id(g, CHANNEL);
        sb.append("Log channel: ").append(ch.isEmpty() ? "not set" : "<#" + ch + ">").append("\n\n");
        for (LogType t : LogType.values()) {
            sb.append(config.flag(g, t.settingKey(), t.on()) ? "🟢 " : "⚪ ").append(t.key()).append(": ").append(t.description()).append('\n');
        }
        Interactions.reply(event, sb.toString());
    }

    private boolean logged(Guild guild, LogType type) {
        return guild != null && modules.isOn(guild.getId(), MODULE) && config.flag(guild.getId(), type.settingKey(), type.on());
    }

    private TextChannel target(Guild guild) {
        TextChannel channel = config.channel(guild, CHANNEL);
        return channel != null && channel.canTalk() ? channel : null;
    }

    private void post(Guild guild, LogType type, Color color, String title, String text) {
        if (!logged(guild, type)) return;
        // What happened in Minecraft is on the console already.
        boolean fromGame = type == LogType.GAME || type == LogType.COMMANDS || type == LogType.OPERATORS;
        if (!fromGame && config.flag(guild.getId(), CONSOLE, true)) console.accept(ConsoleLine.of(guild, title, text));
        TextChannel channel = target(guild);
        if (channel == null) return;
        String body = text.length() > 4000 ? text.substring(0, 4000) : text;
        channel.sendMessageEmbeds(EmbedUtil.base().setColor(color).setTitle(title).setDescription(body).build())
                .setAllowedMentions(EnumSet.noneOf(Message.MentionType.class))
                // A log never pings or buzzes anyone.
                .setSuppressedNotifications(true).queue(ok -> { }, err -> { });
    }

    /** Sends what Minecraft collected since the last time, silently and together. */
    public void flushGame(Supplier<JDA> jda, GameLog log) {
        GameLog.Batch batch = log.take();
        JDA current = jda.get();
        if (current == null || current.getStatus() != JDA.Status.CONNECTED) return;
        for (Guild guild : current.getGuilds()) {
            for (String page : GameLines.pages(batch.game())) post(guild, LogType.GAME, GREEN, "In the game", page);
            for (String page : GameLines.pages(batch.commands())) post(guild, LogType.COMMANDS, ORANGE, "Commands", page);
            for (String page : GameLines.pages(batch.operators())) post(guild, LogType.OPERATORS, RED, "Operators", page);
        }
    }

    @Override
    public void onRoleCreate(RoleCreateEvent event) {
        post(event.getGuild(), LogType.SERVER, GREEN, "Role created", event.getRole().getAsMention() + " (" + event.getRole().getName() + ")");
    }

    @Override
    public void onRoleDelete(RoleDeleteEvent event) {
        post(event.getGuild(), LogType.SERVER, RED, "Role deleted", event.getRole().getName());
    }

    @Override
    public void onRoleUpdateName(RoleUpdateNameEvent event) {
        post(event.getGuild(), LogType.SERVER, ORANGE, "Role renamed", event.getOldName() + " → " + event.getNewName());
    }

    @Override
    public void onRoleUpdatePermissions(RoleUpdatePermissionsEvent event) {
        var added = EnumSet.noneOf(Permission.class);
        added.addAll(event.getNewPermissions());
        added.removeAll(event.getOldPermissions());
        var removed = EnumSet.noneOf(Permission.class);
        removed.addAll(event.getOldPermissions());
        removed.removeAll(event.getNewPermissions());
        post(event.getGuild(), LogType.SERVER, ORANGE, "Role permissions changed", event.getRole().getAsMention()
                + (added.isEmpty() ? "" : "\nAdded: " + names(added)) + (removed.isEmpty() ? "" : "\nRemoved: " + names(removed)));
    }

    private static String names(EnumSet<Permission> permissions) {
        return permissions.stream().map(Permission::getName).collect(Collectors.joining(", "));
    }

    @Override
    public void onChannelUpdateName(ChannelUpdateNameEvent event) {
        post(event.getGuild(), LogType.SERVER, ORANGE, "Channel renamed", event.getOldValue() + " → " + event.getNewValue());
    }

    @Override
    public void onGuildUpdateName(GuildUpdateNameEvent event) {
        post(event.getGuild(), LogType.SERVER, ORANGE, "Server renamed", event.getOldName() + " → " + event.getNewName());
    }

    @Override
    public void onGuildMemberUpdateTimeOut(GuildMemberUpdateTimeOutEvent event) {
        var until = event.getNewTimeOutEnd();
        post(event.getGuild(), LogType.SERVER, until == null ? GREEN : RED, until == null ? "Timeout removed" : "Member timed out",
                event.getMember().getAsMention() + (until == null ? "" : " until <t:" + until.toEpochSecond() + ":f>"));
    }

    /** Posts an audit entry (the "bot" log). Wired to {@link DiscordAudit#onRecord}. */
    public void auditPosted(Supplier<JDA> jda, DiscordAudit.Entry e) {
        JDA current = jda.get();
        if (current == null) return;
        Guild guild = current.getGuildById(e.guildId());
        post(guild, LogType.BOT, EmbedUtil.BLUE, "Staff action: " + e.action(),
                "By <@" + e.actorId() + ">" + (e.target().isEmpty() ? "" : "\nTarget: " + e.target())
                        + (e.detail().isEmpty() ? "" : "\n" + e.detail()));
    }

    @Override
    public void onMessageReceived(MessageReceivedEvent event) {
        if (!event.isFromGuild() || event.getAuthor().isBot() || !logged(event.getGuild(), LogType.MESSAGES)) return;
        cache.put(event.getMessageId(), event.getGuild().getId(), event.getChannel().getId(), event.getAuthor().getId(),
                event.getMessage().getContentRaw());
    }

    @Override
    public void onMessageDelete(MessageDeleteEvent event) {
        if (!event.isFromGuild()) return;
        MessageCache.Cached c = cache.remove(event.getMessageId());
        if (c == null || c.channelId().equals(config.id(event.getGuild().getId(), CHANNEL))) return;
        post(event.getGuild(), LogType.MESSAGES, RED, "Message deleted",
                "<@" + c.authorId() + "> in <#" + c.channelId() + ">\n" + quote(c.content()));
    }

    @Override
    public void onMessageUpdate(MessageUpdateEvent event) {
        if (!event.isFromGuild() || event.getAuthor().isBot()) return;
        MessageCache.Cached c = cache.get(event.getMessageId());
        String now = event.getMessage().getContentRaw();
        cache.put(event.getMessageId(), event.getGuild().getId(), event.getChannel().getId(), event.getAuthor().getId(), now);
        if (c == null || c.content().equals(now)) return;
        post(event.getGuild(), LogType.MESSAGES, ORANGE, "Message edited",
                "<@" + c.authorId() + "> in <#" + c.channelId() + "> ([jump](" + event.getMessage().getJumpUrl() + "))\n**Before**\n"
                        + quote(c.content()) + "\n**After**\n" + quote(now));
    }

    static String quote(String text) {
        if (text == null || text.isEmpty()) return "> *(no text)*";
        String cut = text.length() > 1000 ? text.substring(0, 1000) + "..." : text;
        return "> " + cut.replace("\n", "\n> ");
    }

    @Override
    public void onGuildMemberJoin(GuildMemberJoinEvent event) {
        long created = event.getUser().getTimeCreated().toEpochSecond();
        post(event.getGuild(), LogType.MEMBERS, GREEN, "Member joined",
                event.getUser().getAsMention() + " (" + event.getUser().getName() + ")\nAccount created <t:" + created + ":R>");
    }

    @Override
    public void onGuildMemberRemove(GuildMemberRemoveEvent event) {
        post(event.getGuild(), LogType.MEMBERS, RED, "Member left", event.getUser().getAsMention() + " (" + event.getUser().getName() + ")");
    }

    @Override
    public void onGuildMemberUpdateNickname(GuildMemberUpdateNicknameEvent event) {
        post(event.getGuild(), LogType.MEMBERS, ORANGE, "Nickname changed", event.getMember().getAsMention() + ": "
                + (event.getOldNickname() == null ? "*(none)*" : event.getOldNickname()) + " → "
                + (event.getNewNickname() == null ? "*(none)*" : event.getNewNickname()));
    }

    @Override
    public void onGuildMemberRoleAdd(GuildMemberRoleAddEvent event) {
        post(event.getGuild(), LogType.ROLES, GREEN, "Roles added", event.getMember().getAsMention() + ": " + roles(event.getRoles()));
    }

    @Override
    public void onGuildMemberRoleRemove(GuildMemberRoleRemoveEvent event) {
        post(event.getGuild(), LogType.ROLES, RED, "Roles removed", event.getMember().getAsMention() + ": " + roles(event.getRoles()));
    }

    private static String roles(List<Role> roles) {
        return roles.stream().map(Role::getAsMention).collect(Collectors.joining(", "));
    }

    @Override
    public void onChannelCreate(ChannelCreateEvent event) {
        if (!event.isFromGuild()) return;
        post(event.getGuild(), LogType.CHANNELS, GREEN, "Channel created", event.getChannel().getAsMention() + " (" + event.getChannel().getName() + ")");
    }

    @Override
    public void onChannelDelete(ChannelDeleteEvent event) {
        if (!event.isFromGuild()) return;
        post(event.getGuild(), LogType.CHANNELS, RED, "Channel deleted", "#" + event.getChannel().getName());
    }

    @Override
    public void onGuildVoiceUpdate(GuildVoiceUpdateEvent event) {
        String who = event.getMember().getAsMention();
        if (event.getChannelJoined() != null && event.getChannelLeft() != null) {
            post(event.getGuild(), LogType.VOICE, ORANGE, "Voice move", who + ": " + event.getChannelLeft().getAsMention()
                    + " → " + event.getChannelJoined().getAsMention());
        } else if (event.getChannelJoined() != null) {
            post(event.getGuild(), LogType.VOICE, GREEN, "Voice join", who + " joined " + event.getChannelJoined().getAsMention());
        } else if (event.getChannelLeft() != null) {
            post(event.getGuild(), LogType.VOICE, RED, "Voice leave", who + " left " + event.getChannelLeft().getAsMention());
        }
    }

    @Override
    public void onGuildBan(GuildBanEvent event) {
        post(event.getGuild(), LogType.MODERATION, RED, "Member banned", event.getUser().getAsMention() + " (" + event.getUser().getName() + ")");
    }

    @Override
    public void onGuildUnban(GuildUnbanEvent event) {
        post(event.getGuild(), LogType.MODERATION, GREEN, "Member unbanned", event.getUser().getAsMention() + " (" + event.getUser().getName() + ")");
    }
}
