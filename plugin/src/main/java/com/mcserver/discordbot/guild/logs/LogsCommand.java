package com.mcserver.discordbot.guild.logs;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.guild.DiscordAudit;
import com.mcserver.discordbot.guild.GuildConfig;
import com.mcserver.discordbot.guild.GuildModules;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.guild.Staff;
import com.mcserver.discordbot.bridge.BridgeFormat;
import com.mcserver.discordbot.guild.status.StatusBoardCommand;
import com.mcserver.discordbot.setup.SetupService;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.events.guild.GuildAuditLogEntryCreateEvent;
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

    /** One plain line, with no pings and no sound. */
    private void post(Guild guild, LogType type, String text) {
        post(guild, type, text, false);
    }

    /** What deserves a second look, such as a deletion: the same line with a red bar. */
    private void alert(Guild guild, LogType type, String text) {
        post(guild, type, text, true);
    }

    private void post(Guild guild, LogType type, String text, boolean red) {
        if (!logged(guild, type)) return;
        // What happened in Minecraft is on the console already.
        boolean fromGame = type == LogType.GAME || type == LogType.COMMANDS || type == LogType.OPERATORS;
        if (!fromGame && config.flag(guild.getId(), CONSOLE, true)) console.accept(ConsoleLine.of(guild, text));
        TextChannel channel = target(guild);
        if (channel == null) return;
        String body = text.length() > 1900 && !red ? text.substring(0, 1900) : text.length() > 4000 ? text.substring(0, 4000) : text;
        var send = red ? channel.sendMessageEmbeds(new EmbedBuilder().setColor(RED).setDescription(body).build()) : channel.sendMessage(body);
        send.setAllowedMentions(EnumSet.noneOf(Message.MentionType.class))
                // A log never pings or buzzes anyone.
                .setSuppressedNotifications(true).queue(ok -> { }, err -> { });
    }

    /** Sends what Minecraft collected since the last time, silently and together. */
    public void flushGame(Supplier<JDA> jda, GameLog log) {
        GameLog.Batch batch = log.take();
        JDA current = jda.get();
        if (current == null || current.getStatus() != JDA.Status.CONNECTED) return;
        for (Guild guild : current.getGuilds()) {
            // Plain messages are shorter than embeds.
            for (String page : GameLines.pages(batch.game(), 1900)) post(guild, LogType.GAME, page);
            for (String page : GameLines.pages(batch.commands(), 1900)) post(guild, LogType.COMMANDS, page);
            for (String page : GameLines.pages(batch.operators(), 1900)) post(guild, LogType.OPERATORS, page);
            for (String page : GameLines.pages(batch.alerts())) alert(guild, LogType.OPERATORS, page);
        }
    }

    /** Whether the audit log tells who did it. Then channels and roles are written from there, not from the plain events. */
    private static boolean namesWho(Guild guild) {
        return guild.getSelfMember().hasPermission(Permission.VIEW_AUDIT_LOGS);
    }

    @Override
    public void onGuildAuditLogEntryCreate(GuildAuditLogEntryCreateEvent event) {
        var entry = event.getEntry();
        Guild guild = event.getGuild();
        if (!namesWho(guild)) return;
        var change = entry.getChangeByKey("name");
        String was = change == null ? null : change.getOldValue();
        String is = change == null ? null : change.getNewValue();
        String by = " by <@" + entry.getUserId() + ">";
        var channel = guild.getGuildChannelById(entry.getTargetIdLong());
        var role = guild.getRoleById(entry.getTargetIdLong());
        switch (entry.getType()) {
            case CHANNEL_CREATE -> post(guild, LogType.CHANNELS, "Channel created: #" + shown(is != null ? is : channel == null ? "?" : channel.getName()) + by);
            case CHANNEL_DELETE -> alert(guild, LogType.CHANNELS, "**Channel deleted:** #" + shown(was != null ? was : "?") + by);
            case CHANNEL_UPDATE -> {
                if (was != null && is != null && !ownRename(guild, entry.getTargetId())) {
                    post(guild, LogType.SERVER, "Channel renamed: " + shown(was) + " to " + shown(is) + by);
                }
            }
            case ROLE_CREATE -> post(guild, LogType.SERVER, "Role created: " + shown(is != null ? is : role == null ? "?" : role.getName()) + by);
            case ROLE_DELETE -> alert(guild, LogType.SERVER, "**Role deleted:** " + shown(was != null ? was : "?") + by);
            case ROLE_UPDATE -> {
                if (was != null && is != null) post(guild, LogType.SERVER, "Role renamed: " + shown(was) + " to " + shown(is) + by);
            }
            default -> { }
        }
    }

    private static String shown(String name) {
        return BridgeFormat.escapeMarkdown(name);
    }

    /** The bot renames the channels that show the address, the version, the players and counters all the time. */
    private boolean ownRename(Guild guild, String channelId) {
        String g = guild.getId();
        for (String key : SetupService.INFO_CHANNEL_KEYS) if (channelId.equals(config.text(g, key, ""))) return true;
        return StatusBoardCommand.counterIds(config, g).contains(channelId);
    }

    @Override
    public void onRoleCreate(RoleCreateEvent event) {
        if (!namesWho(event.getGuild())) post(event.getGuild(), LogType.SERVER, "Role created: " + shown(event.getRole().getName()));
    }

    @Override
    public void onRoleDelete(RoleDeleteEvent event) {
        if (!namesWho(event.getGuild())) alert(event.getGuild(), LogType.SERVER, "**Role deleted:** " + shown(event.getRole().getName()));
    }

    @Override
    public void onRoleUpdateName(RoleUpdateNameEvent event) {
        if (!namesWho(event.getGuild())) post(event.getGuild(), LogType.SERVER, "Role renamed: " + shown(event.getOldName()) + " to " + shown(event.getNewName()));
    }

    @Override
    public void onRoleUpdatePermissions(RoleUpdatePermissionsEvent event) {
        var added = EnumSet.noneOf(Permission.class);
        added.addAll(event.getNewPermissions());
        added.removeAll(event.getOldPermissions());
        var removed = EnumSet.noneOf(Permission.class);
        removed.addAll(event.getOldPermissions());
        removed.removeAll(event.getNewPermissions());
        post(event.getGuild(), LogType.SERVER, "Role permissions changed: " + shown(event.getRole().getName())
                + (added.isEmpty() ? "" : ". Added: " + names(added)) + (removed.isEmpty() ? "" : ". Removed: " + names(removed)));
    }

    private static String names(EnumSet<Permission> permissions) {
        return permissions.stream().map(Permission::getName).collect(Collectors.joining(", "));
    }

    @Override
    public void onChannelUpdateName(ChannelUpdateNameEvent event) {
        if (!namesWho(event.getGuild()) && !ownRename(event.getGuild(), event.getEntity().getId())) {
            post(event.getGuild(), LogType.SERVER, "Channel renamed: " + shown(String.valueOf(event.getOldValue())) + " to " + shown(String.valueOf(event.getNewValue())));
        }
    }

    @Override
    public void onGuildUpdateName(GuildUpdateNameEvent event) {
        post(event.getGuild(), LogType.SERVER, "Server renamed: " + shown(event.getOldName()) + " to " + shown(event.getNewName()));
    }

    @Override
    public void onGuildMemberUpdateTimeOut(GuildMemberUpdateTimeOutEvent event) {
        var until = event.getNewTimeOutEnd();
        String who = event.getMember().getAsMention();
        post(event.getGuild(), LogType.SERVER, until == null ? "Timeout removed: " + who : who + " got a timeout until <t:" + until.toEpochSecond() + ":f>");
    }

    /** Posts an audit entry (the "bot" log). Wired to {@link DiscordAudit#onRecord}. */
    public void auditPosted(Supplier<JDA> jda, DiscordAudit.Entry e) {
        JDA current = jda.get();
        if (current == null) return;
        Guild guild = current.getGuildById(e.guildId());
        post(guild, LogType.BOT, e.action() + (e.target().isEmpty() ? "" : " " + e.target())
                + (e.detail().isEmpty() ? "" : " (" + e.detail() + ")") + " by <@" + e.actorId() + ">");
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
        alert(event.getGuild(), LogType.MESSAGES, "**Message deleted:** <@" + c.authorId() + "> in <#" + c.channelId() + ">\n" + quote(c.content()));
    }

    @Override
    public void onMessageUpdate(MessageUpdateEvent event) {
        if (!event.isFromGuild() || event.getAuthor().isBot()) return;
        MessageCache.Cached c = cache.get(event.getMessageId());
        String now = event.getMessage().getContentRaw();
        cache.put(event.getMessageId(), event.getGuild().getId(), event.getChannel().getId(), event.getAuthor().getId(), now);
        if (c == null || c.content().equals(now)) return;
        post(event.getGuild(), LogType.MESSAGES, "Message edited: <@" + c.authorId() + "> in <#" + c.channelId() + "> ([jump](<"
                + event.getMessage().getJumpUrl() + ">))\nBefore:\n" + quote(c.content()) + "\nAfter:\n" + quote(now));
    }

    static String quote(String text) {
        if (text == null || text.isEmpty()) return "> *(no text)*";
        String cut = text.length() > 1000 ? text.substring(0, 1000) + "..." : text;
        return "> " + cut.replace("\n", "\n> ");
    }

    @Override
    public void onGuildMemberJoin(GuildMemberJoinEvent event) {
        long created = event.getUser().getTimeCreated().toEpochSecond();
        post(event.getGuild(), LogType.MEMBERS, shown(event.getUser().getName()) + " joined the Discord server (account made <t:" + created + ":R>)");
    }

    @Override
    public void onGuildMemberRemove(GuildMemberRemoveEvent event) {
        post(event.getGuild(), LogType.MEMBERS, shown(event.getUser().getName()) + " left the Discord server");
    }

    @Override
    public void onGuildMemberUpdateNickname(GuildMemberUpdateNicknameEvent event) {
        post(event.getGuild(), LogType.MEMBERS, "Nickname of " + event.getMember().getAsMention() + ": "
                + (event.getOldNickname() == null ? "(none)" : shown(event.getOldNickname())) + " to "
                + (event.getNewNickname() == null ? "(none)" : shown(event.getNewNickname())));
    }

    @Override
    public void onGuildMemberRoleAdd(GuildMemberRoleAddEvent event) {
        post(event.getGuild(), LogType.ROLES, event.getMember().getAsMention() + " got " + roles(event.getRoles()));
    }

    @Override
    public void onGuildMemberRoleRemove(GuildMemberRoleRemoveEvent event) {
        post(event.getGuild(), LogType.ROLES, event.getMember().getAsMention() + " lost " + roles(event.getRoles()));
    }

    private static String roles(List<Role> roles) {
        return roles.stream().map(Role::getAsMention).collect(Collectors.joining(", "));
    }

    @Override
    public void onChannelCreate(ChannelCreateEvent event) {
        if (!event.isFromGuild() || namesWho(event.getGuild())) return;
        post(event.getGuild(), LogType.CHANNELS, "Channel created: #" + shown(event.getChannel().getName()));
    }

    @Override
    public void onChannelDelete(ChannelDeleteEvent event) {
        if (!event.isFromGuild() || namesWho(event.getGuild())) return;
        alert(event.getGuild(), LogType.CHANNELS, "**Channel deleted:** #" + shown(event.getChannel().getName()));
    }

    @Override
    public void onGuildVoiceUpdate(GuildVoiceUpdateEvent event) {
        String who = event.getMember().getAsMention();
        if (event.getChannelJoined() != null && event.getChannelLeft() != null) {
            post(event.getGuild(), LogType.VOICE, who + " moved from " + event.getChannelLeft().getAsMention() + " to " + event.getChannelJoined().getAsMention());
        } else if (event.getChannelJoined() != null) {
            post(event.getGuild(), LogType.VOICE, who + " joined " + event.getChannelJoined().getAsMention());
        } else if (event.getChannelLeft() != null) {
            post(event.getGuild(), LogType.VOICE, who + " left " + event.getChannelLeft().getAsMention());
        }
    }

    @Override
    public void onGuildBan(GuildBanEvent event) {
        alert(event.getGuild(), LogType.MODERATION, shown(event.getUser().getName()) + " was banned");
    }

    @Override
    public void onGuildUnban(GuildUnbanEvent event) {
        post(event.getGuild(), LogType.MODERATION, shown(event.getUser().getName()) + " was unbanned");
    }
}
