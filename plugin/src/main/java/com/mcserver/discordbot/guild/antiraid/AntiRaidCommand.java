package com.mcserver.discordbot.guild.antiraid;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.guild.DiscordAudit;
import com.mcserver.discordbot.guild.GuildConfig;
import com.mcserver.discordbot.guild.GuildModules;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.guild.Staff;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.guild.member.GuildMemberJoinEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;

import java.time.Duration;
import java.time.OffsetDateTime;

/**
 * Anti-raid. Counts joins per server; a flood starts raid mode, staff are alerted once, and (only if the server chose
 * {@code kick}) members with young accounts who join during the raid are kicked with a reason. Kicks are audited.
 * Staff can start or lift raid mode by hand. The default action is alert-only, so nobody is removed until a manager
 * opts in.
 */
public class AntiRaidCommand extends ListenerAdapter implements BotCommand, SlashCapable {

    public static final String MODULE = "antiraid";
    public static final String JOINS = "antiraid.joins";
    public static final String SECONDS = "antiraid.seconds";
    public static final String ACTION = "antiraid.action";
    public static final String MINUTES = "antiraid.raid-minutes";
    public static final String YOUNG_DAYS = "antiraid.young-days";
    public static final String CHANNEL = "antiraid.alert-channel-id";

    private final RaidDetector detector = new RaidDetector();
    private final GuildConfig config;
    private final GuildModules modules;
    private final DiscordAudit audit;

    public AntiRaidCommand(GuildConfig config, GuildModules modules, DiscordAudit audit) {
        this.config = config;
        this.modules = modules;
        this.audit = audit;
    }

    @Override public String getName() { return "antiraid"; }
    @Override public String getDescription() { return "Join-flood protection: status, settings, start and lift raid mode"; }
    @Override public String getUsage() { return "/antiraid <status|config|start|lift>"; }
    @Override public String getExample() { return "/antiraid config joins:8 seconds:10 action:kick"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        event.replyPrivate("Please use the slash command: " + getUsage());
    }

    @Override
    public CommandData getSlashData() {
        return Commands.slash("antiraid", "Join-flood protection: status, settings, start and lift raid mode").addSubcommands(
                new SubcommandData("status", "Show the settings and whether raid mode is on"),
                new SubcommandData("config", "Change when raid mode starts and what it does").addOptions(
                        new OptionData(OptionType.INTEGER, "joins", "Joins that count as a flood", false).setRequiredRange(3, 100),
                        new OptionData(OptionType.INTEGER, "seconds", "Within this many seconds", false).setRequiredRange(2, 600),
                        new OptionData(OptionType.STRING, "action", "alert only, or kick young accounts during a raid", false)
                                .addChoice("alert", "alert").addChoice("kick", "kick"),
                        new OptionData(OptionType.INTEGER, "minutes", "How long raid mode lasts", false).setRequiredRange(1, 240),
                        new OptionData(OptionType.INTEGER, "young_days", "Accounts younger than this are kicked (0 = all)", false)
                                .setRequiredRange(0, 365),
                        new OptionData(OptionType.CHANNEL, "alert_channel", "Where staff are alerted", false)),
                new SubcommandData("start", "Start raid mode now"),
                new SubcommandData("lift", "End raid mode"));
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = event.getGuild();
        if (guild == null || !Staff.isModerator(event.getMember(), config)) {
            Interactions.reply(event, "You need to be staff to use this command.");
            return;
        }
        String g = guild.getId();
        long now = System.currentTimeMillis() / 1000;
        String sub = event.getSubcommandName() == null ? "status" : event.getSubcommandName();
        switch (sub) {
            case "config" -> {
                if (!Staff.isManager(event.getMember())) {
                    Interactions.reply(event, "You need the Manage Server permission to change these settings.");
                    return;
                }
                setIf(event, g, "joins", JOINS);
                setIf(event, g, "seconds", SECONDS);
                setIf(event, g, "minutes", MINUTES);
                setIf(event, g, "young_days", YOUNG_DAYS);
                String action = event.getOption("action", OptionMapping::getAsString);
                if (action != null) config.set(g, ACTION, action);
                var ch = event.getOption("alert_channel", OptionMapping::getAsChannel);
                if (ch != null) config.set(g, CHANNEL, ch.getId());
                audit.record(g, event.getUser().getId(), "antiraid.config", "", status(g, now));
                Interactions.reply(event, "Saved.\n" + status(g, now));
            }
            case "start" -> {
                detector.start(g, now, (int) minutes(g) * 60);
                audit.record(g, event.getUser().getId(), "antiraid.start", "", "");
                alert(guild, "Raid mode was started by " + event.getUser().getAsMention() + ".");
                Interactions.reply(event, "Raid mode is on for " + minutes(g) + " minutes.");
            }
            case "lift" -> {
                detector.lift(g);
                audit.record(g, event.getUser().getId(), "antiraid.lift", "", "");
                alert(guild, "Raid mode was lifted by " + event.getUser().getAsMention() + ".");
                Interactions.reply(event, "Raid mode is off.");
            }
            default -> Interactions.reply(event, status(g, now));
        }
    }

    private void setIf(SlashCommandInteractionEvent event, String g, String option, String key) {
        Long value = event.getOption(option, OptionMapping::getAsLong);
        if (value != null) config.set(g, key, String.valueOf(value));
    }

    private long minutes(String g) {
        return config.number(g, MINUTES, 10, 1, 240);
    }

    private String status(String g, long now) {
        long left = detector.remaining(g, now);
        String ch = config.id(g, CHANNEL);
        return "Raid mode: " + (left > 0 ? "**ON** (" + (left / 60 + 1) + " min left)" : "off")
                + "\nFlood: " + config.number(g, JOINS, 10, 3, 100) + " joins in " + config.number(g, SECONDS, 10, 2, 600) + " seconds"
                + "\nAction: " + ("kick".equals(config.text(g, ACTION, "alert"))
                        ? "kick accounts younger than " + config.number(g, YOUNG_DAYS, 7, 0, 365) + " days" : "alert only")
                + "\nLasts: " + minutes(g) + " minutes after the last join"
                + "\nAlerts: " + (ch.isEmpty() ? "not set" : "<#" + ch + ">");
    }

    @Override
    public void onGuildMemberJoin(GuildMemberJoinEvent event) {
        Guild guild = event.getGuild();
        String g = guild.getId();
        if (event.getUser().isBot() || !modules.isOn(g, MODULE)) return;
        long now = System.currentTimeMillis() / 1000;
        RaidDetector.Result result = detector.join(g, now, (int) config.number(g, JOINS, 10, 3, 100),
                (int) config.number(g, SECONDS, 10, 2, 600), (int) minutes(g) * 60);
        if (result == RaidDetector.Result.NORMAL) return;
        if (result == RaidDetector.Result.RAID_STARTED) {
            String self = guild.getSelfMember().getAsMention();
            audit.record(g, guild.getSelfMember().getId(), "antiraid.detected", "", "join flood");
            alert(guild, "⚠️ Join flood detected: raid mode is on for " + minutes(g) + " minutes. "
                    + ("kick".equals(config.text(g, ACTION, "alert")) ? self + " will kick young accounts that join." : "Alert only.")
                    + " Lift it with /antiraid lift.");
        }
        if (!"kick".equals(config.text(g, ACTION, "alert"))) return;
        Member member = event.getMember();
        long age = Duration.between(member.getUser().getTimeCreated(), OffsetDateTime.now()).toDays();
        if (!RaidDetector.suspicious(age, config.number(g, YOUNG_DAYS, 7, 0, 365))) return;
        if (!guild.getSelfMember().hasPermission(Permission.KICK_MEMBERS) || !guild.getSelfMember().canInteract(member)) return;
        guild.kick(member).reason("Anti-raid: joined during a join flood").queue(
                ok -> audit.record(g, guild.getSelfMember().getId(), "antiraid.kick", member.getId(), "account " + age + " days old"),
                err -> { });
    }

    private void alert(Guild guild, String text) {
        TextChannel channel = config.channel(guild, CHANNEL);
        if (channel == null || !channel.canTalk()) return;
        channel.sendMessageEmbeds(EmbedUtil.base().setTitle("Anti-raid").setDescription(text).build()).queue(ok -> { }, err -> { });
    }
}
