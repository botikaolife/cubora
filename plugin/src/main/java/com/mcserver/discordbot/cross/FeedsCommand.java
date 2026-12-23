package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.guild.Staff;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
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
import java.util.List;

/**
 * {@code /mcfeeds}: which Minecraft news goes to which channel of this server. Chat, joins and deaths stay with
 * {@code /bridge}. Staff news is refused in a channel everyone can read, both when it is set and when it is posted.
 */
public final class FeedsCommand implements CrossCommand, SlashCapable {

    private final CrossContext ctx;
    private final FeedStore store;
    private final Cursors cursors;

    public FeedsCommand(CrossContext ctx, FeedStore store, Cursors cursors) {
        this.ctx = ctx;
        this.store = store;
        this.cursors = cursors;
    }

    @Override public String getName() { return "mcfeeds"; }
    @Override public String getDescription() { return "Post Minecraft reports, punishments, auctions and more in channels"; }
    @Override public String getUsage() { return "/mcfeeds <list|set|off>"; }
    @Override public String getExample() { return "/mcfeeds set feed:player reports channel:#staff"; }

    @Override
    public CommandData getSlashData() {
        OptionData on = new OptionData(OptionType.STRING, "feed", "Which news", true);
        OptionData off = new OptionData(OptionType.STRING, "feed", "Which news", true);
        for (FeedKind k : FeedKind.values()) {
            on.addChoice(k.label(), k.name());
            off.addChoice(k.label(), k.name());
        }
        return Commands.slash("mcfeeds", "Post Minecraft reports, punishments, auctions and more in channels").addSubcommands(
                new SubcommandData("list", "Show where each feed goes"),
                new SubcommandData("set", "Post a feed in a channel").addOptions(on, new OptionData(OptionType.CHANNEL, "channel", "Where to post it", true)),
                new SubcommandData("off", "Stop a feed").addOptions(off));
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = ctx.guildOf(event, CrossModules.FEEDS);
        if (guild == null) return;
        if (!Staff.isManager(event.getMember())) {
            Interactions.reply(event, "You need the Manage Server permission to change feeds.");
            return;
        }
        String sub = event.getSubcommandName() == null ? "list" : event.getSubcommandName();
        if (sub.equals("list")) {
            StringBuilder sb = new StringBuilder();
            List<FeedStore.Route> routes = store.routes();
            for (FeedKind k : FeedKind.values()) {
                String channel = routes.stream().filter(r -> r.guildId().equals(guild.getId()) && r.kind() == k).map(FeedStore.Route::channelId).findFirst().orElse(null);
                String problem = channel == null ? null : problem(guild, k, guild.getTextChannelById(channel));
                sb.append(channel == null ? "⚪ " : problem == null ? "🟢 " : "⚠️ ").append(k.label()).append(channel == null ? "" : " → <#" + channel + ">")
                        .append(problem == null ? "" : " (" + problem + ")").append('\n');
            }
            Interactions.reply(event, sb + "Chat, joins, deaths and server start or stop: `/bridge`.");
            return;
        }
        FeedKind kind = FeedKind.valueOf(event.getOption("feed", OptionMapping::getAsString));
        if (sub.equals("off")) {
            store.set(guild.getId(), kind, null);
            ctx.audit(guild, event.getUser(), "mcfeeds.off", kind.name(), "");
            Interactions.reply(event, "Stopped: " + kind.label() + ".");
            return;
        }
        // Minecraft staff news can hold player names and reasons, so it also needs the Minecraft staff tier.
        if (kind.staff() && !ctx.tier(event.getMember()).atLeast(com.mcserver.discordbot.admin.Tier.ADMIN)) {
            Interactions.reply(event, CrossContext.needs(com.mcserver.discordbot.admin.Tier.ADMIN));
            return;
        }
        GuildChannel picked = event.getOption("channel", OptionMapping::getAsChannel);
        TextChannel channel = picked instanceof TextChannel t ? t : null;
        String problem = problem(guild, kind, channel);
        if (problem != null) {
            Interactions.reply(event, "Can't post there: " + problem + ".");
            return;
        }
        store.set(guild.getId(), kind, channel.getId());
        ctx.audit(guild, event.getUser(), "mcfeeds.set", kind.name(), "#" + channel.getName());
        Interactions.reply(event, "New " + kind.label() + " are posted in " + channel.getAsMention() + ".");
    }

    private static String problem(Guild guild, FeedKind kind, TextChannel channel) {
        if (channel == null) return "it is not a text channel";
        if (!channel.canTalk()) return "I can't write there";
        if (kind.staff() && guild.getPublicRole().hasPermission(channel, Permission.VIEW_CHANNEL)) return "everyone can read it and this is staff news";
        return null;
    }

    /** Timer task: posts what is new. Several rows go in one message. */
    public void tick() {
        JDA jda = ctx.connected();
        if (jda == null) return;
        long now = CrossContext.now();
        List<FeedStore.Route> routes = store.routes();
        for (FeedKind kind : FeedKind.values()) {
            List<String> lines = new ArrayList<>();
            for (String source : FeedStore.sources(kind)) {
                String name = "feed." + source;
                long cursor = cursors.get(name, FeedStore.endSql(source));
                List<FeedStore.Item> items = store.after(source, cursor, ctx.game.config().currencySymbol());
                for (FeedStore.Item item : items) if (item.at() >= now - Cursors.STALE_SECONDS) lines.add(CrossContext.clip(item.text(), 450));
                if (!items.isEmpty()) cursors.set(name, items.get(items.size() - 1).cursor());
            }
            if (lines.isEmpty()) continue;
            for (FeedStore.Route route : routes) {
                if (route.kind() != kind || !ctx.modules.isOn(route.guildId(), CrossModules.FEEDS)) continue;
                Guild guild = jda.getGuildById(route.guildId());
                TextChannel channel = guild == null ? null : guild.getTextChannelById(route.channelId());
                if (guild == null || problem(guild, kind, channel) != null) continue;
                for (String part : pack(lines, 1900)) {
                    channel.sendMessage(part).setAllowedMentions(List.<Message.MentionType>of()).queue(ok -> { }, err -> { });
                }
            }
        }
    }

    /** Joins lines into as few messages as possible. */
    static List<String> pack(List<String> lines, int max) {
        List<String> out = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            if (sb.length() > 0 && sb.length() + 1 + line.length() > max) {
                out.add(sb.toString());
                sb.setLength(0);
            }
            if (sb.length() > 0) sb.append('\n');
            sb.append(line);
        }
        if (sb.length() > 0) out.add(sb.toString());
        return out;
    }
}
