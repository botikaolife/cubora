package com.mcserver.discordbot.guild.status;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.guild.DiscordAudit;
import com.mcserver.discordbot.guild.GuildConfig;
import com.mcserver.discordbot.guild.GuildModules;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.guild.Staff;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Status boards: one message the bot keeps up to date (members, boosts and, when the Minecraft server answers, who is
 * online) and up to five counter channels whose names show a number. Refresh intervals are per server; counters
 * refresh at most every ten minutes because Discord limits channel renames.
 */
public class StatusBoardCommand implements BotCommand, SlashCapable {

    public static final String MODULE = "statusboard";
    static final String CHANNEL = "statusboard.channel-id";
    static final String MESSAGE = "statusboard.message-id";
    public static final String MINUTES = "statusboard.minutes";
    static final String COUNTERS = "statusboard.counters";

    /** The Minecraft numbers, or null when the server can't be asked. Called on the timer thread. */
    public record Minecraft(int online, int max, String version) { }

    private final GuildConfig config;
    private final GuildModules modules;
    private final DiscordAudit audit;
    private final Supplier<JDA> jda;
    private final Supplier<Minecraft> minecraft;
    private final Map<String, Long> lastBoard = new ConcurrentHashMap<>();
    private final Map<String, Long> lastCounters = new ConcurrentHashMap<>();

    public StatusBoardCommand(GuildConfig config, GuildModules modules, DiscordAudit audit, Supplier<JDA> jda, Supplier<Minecraft> minecraft) {
        this.config = config;
        this.modules = modules;
        this.audit = audit;
        this.jda = jda;
        this.minecraft = minecraft;
    }

    @Override public String getName() { return "statusboard"; }
    @Override public String getDescription() { return "A self-updating status message and counter channels"; }
    @Override public String getUsage() { return "/statusboard <post|counter|remove|status>"; }
    @Override public String getExample() { return "/statusboard counter channel:#members text:Members: {humans}"; }
    @Override public String getCategory() { return "Community"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        event.replyPrivate("Please use the slash command: " + getUsage());
    }

    @Override
    public CommandData getSlashData() {
        return Commands.slash("statusboard", "A self-updating status message and counter channels").addSubcommands(
                new SubcommandData("post", "Post the status message here or in a channel").addOptions(
                        new OptionData(OptionType.CHANNEL, "channel", "Where (default: here)", false),
                        new OptionData(OptionType.INTEGER, "minutes", "Refresh every this many minutes (default 5)", false)
                                .setRequiredRange(2, 1440)),
                new SubcommandData("counter", "Make a channel's name show a number").addOptions(
                        new OptionData(OptionType.CHANNEL, "channel", "A voice or text channel to rename", true),
                        new OptionData(OptionType.STRING, "text", "Like Members: {humans}; also {members} {bots} {boosts} {online}", true)
                                .setMaxLength(90)),
                new SubcommandData("remove", "Stop updating the status message or a counter").addOptions(
                        new OptionData(OptionType.CHANNEL, "channel", "The counter channel (leave out for the status message)", false)),
                new SubcommandData("status", "Show what is being updated"));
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
        GuildChannel picked = event.getOption("channel", OptionMapping::getAsChannel);
        switch (sub) {
            case "post" -> {
                TextChannel channel = picked instanceof TextChannel t ? t : event.getChannel() instanceof TextChannel t2 ? t2 : null;
                if (channel == null || !channel.canTalk()) {
                    Interactions.reply(event, "I can't post in that channel.");
                    return;
                }
                Long minutes = event.getOption("minutes", OptionMapping::getAsLong);
                if (minutes != null) config.set(g, MINUTES, String.valueOf(minutes));
                channel.sendMessageEmbeds(board(guild, null).build()).queue(msg -> {
                    config.set(g, CHANNEL, channel.getId());
                    config.set(g, MESSAGE, msg.getId());
                    lastBoard.remove(g);
                    audit.record(g, event.getUser().getId(), "statusboard.post", channel.getId(), "");
                    Interactions.reply(event, "Status message posted; it refreshes every " + config.number(g, MINUTES, 5, 2, 1440) + " minutes.");
                }, err -> Interactions.reply(event, "Couldn't post: " + err.getMessage()));
            }
            case "counter" -> {
                if (picked == null) return;
                if (!guild.getSelfMember().hasPermission(picked, net.dv8tion.jda.api.Permission.MANAGE_CHANNEL)) {
                    Interactions.reply(event, "I need Manage Channels on " + picked.getAsMention() + " to rename it.");
                    return;
                }
                List<StatusFormat.Counter> counters = new ArrayList<>(StatusFormat.parse(config.text(g, COUNTERS, "")));
                counters.removeIf(c -> c.channelId().equals(picked.getId()));
                if (counters.size() >= StatusFormat.MAX_COUNTERS) {
                    Interactions.reply(event, "A server can have at most " + StatusFormat.MAX_COUNTERS + " counters.");
                    return;
                }
                counters.add(new StatusFormat.Counter(picked.getId(), event.getOption("text", OptionMapping::getAsString)));
                config.set(g, COUNTERS, StatusFormat.format(counters));
                lastCounters.remove(g);
                audit.record(g, event.getUser().getId(), "statusboard.counter", picked.getId(), "");
                Interactions.reply(event, picked.getAsMention() + " will show the number within a minute, then every 10 minutes.");
            }
            case "remove" -> {
                if (picked == null) {
                    config.set(g, CHANNEL, "");
                    config.set(g, MESSAGE, "");
                } else {
                    List<StatusFormat.Counter> counters = new ArrayList<>(StatusFormat.parse(config.text(g, COUNTERS, "")));
                    counters.removeIf(c -> c.channelId().equals(picked.getId()));
                    config.set(g, COUNTERS, StatusFormat.format(counters));
                }
                audit.record(g, event.getUser().getId(), "statusboard.remove", picked == null ? "message" : picked.getId(), "");
                Interactions.reply(event, "Stopped updating it. Nothing was deleted.");
            }
            default -> {
                String ch = config.id(g, CHANNEL);
                StringBuilder sb = new StringBuilder("Status message: " + (ch.isEmpty() ? "none" : "<#" + ch + ">, every "
                        + config.number(g, MINUTES, 5, 2, 1440) + " minutes") + "\nCounters:");
                for (StatusFormat.Counter c : StatusFormat.parse(config.text(g, COUNTERS, ""))) {
                    sb.append("\n<#").append(c.channelId()).append(">: ").append(c.template());
                }
                Interactions.reply(event, sb.toString());
            }
        }
    }

    /** The channels whose names show a number. */
    public static List<String> counterIds(GuildConfig config, String guildId) {
        return StatusFormat.parse(config.text(guildId, COUNTERS, "")).stream().map(StatusFormat.Counter::channelId).toList();
    }

    /** The server stops: the status message says so. The requests are handed back so that the caller can wait for them. */
    public List<java.util.concurrent.CompletableFuture<?>> offline() {
        List<java.util.concurrent.CompletableFuture<?>> sent = new ArrayList<>();
        JDA current = jda.get();
        if (current == null || current.getStatus() != JDA.Status.CONNECTED) return sent;
        for (Guild guild : current.getGuilds()) {
            TextChannel channel = config.channel(guild, CHANNEL);
            if (modules.isOn(guild.getId(), MODULE) && channel != null && !config.id(guild.getId(), MESSAGE).isEmpty()) {
                EmbedBuilder embed = board(guild, null);
                embed.clearFields().addField("Members", values(guild, null).get("humans"), true).addField("Minecraft", "🔴 Offline", false);
                sent.add(channel.editMessageEmbedsById(config.id(guild.getId(), MESSAGE), embed.build()).submit(false));
            }
        }
        return sent;
    }

    private Map<String, String> values(Guild guild, Minecraft mc) {
        Map<String, String> v = new LinkedHashMap<>();
        long bots = guild.getMembers().stream().filter(m -> m.getUser().isBot()).count();
        v.put("members", String.valueOf(guild.getMemberCount()));
        v.put("humans", String.valueOf(Math.max(0, guild.getMemberCount() - bots)));
        v.put("bots", String.valueOf(bots));
        v.put("boosts", String.valueOf(guild.getBoostCount()));
        v.put("online", mc == null ? "?" : String.valueOf(mc.online()));
        v.put("max", mc == null ? "?" : String.valueOf(mc.max()));
        return v;
    }

    private EmbedBuilder board(Guild guild, Minecraft mc) {
        Map<String, String> v = values(guild, mc);
        EmbedBuilder e = EmbedUtil.base().setTitle(guild.getName() + " status")
                .addField("Members", v.get("humans"), true)
                .addField("Boosts", v.get("boosts"), true);
        if (mc != null) {
            e.addField("Minecraft", "🟢 " + mc.online() + "/" + mc.max() + " online" + (mc.version() == null ? "" : " · " + mc.version()), false);
        } else {
            e.addField("Minecraft", "status unavailable", false);
        }
        return e.setFooter("Updates automatically");
    }

    /** Timer task, every minute: refreshes boards and counters that are due. */
    public void tick() {
        JDA current = jda.get();
        if (current == null || current.getStatus() != JDA.Status.CONNECTED) return;
        long now = System.currentTimeMillis() / 1000;
        Minecraft mc = null;
        boolean asked = false;
        for (Guild guild : current.getGuilds()) {
            String g = guild.getId();
            if (!modules.isOn(g, MODULE)) continue;
            boolean boardDue = !config.id(g, MESSAGE).isEmpty()
                    && StatusFormat.due(lastBoard.getOrDefault(g, 0L), now, config.number(g, MINUTES, 5, 2, 1440) * 60);
            List<StatusFormat.Counter> counters = StatusFormat.parse(config.text(g, COUNTERS, ""));
            boolean countersDue = !counters.isEmpty() && StatusFormat.due(lastCounters.getOrDefault(g, 0L), now, StatusFormat.COUNTER_MIN_SECONDS);
            if (!boardDue && !countersDue) continue;
            if (!asked) {
                asked = true;
                try {
                    mc = minecraft.get();
                } catch (RuntimeException e) {
                    mc = null;
                }
            }
            if (boardDue) {
                lastBoard.put(g, now);
                TextChannel channel = config.channel(guild, CHANNEL);
                if (channel != null) {
                    channel.editMessageEmbedsById(config.id(g, MESSAGE), board(guild, mc).build()).queue(ok -> { }, err -> { });
                }
            }
            if (countersDue) {
                lastCounters.put(g, now);
                Map<String, String> v = values(guild, mc);
                for (StatusFormat.Counter c : counters) {
                    GuildChannel channel = guild.getGuildChannelById(c.channelId());
                    if (channel == null) continue;
                    String name = StatusFormat.render(c.template(), v);
                    if (!name.equals(channel.getName())) channel.getManager().setName(name).queue(ok -> { }, err -> { });
                }
            }
        }
    }
}
