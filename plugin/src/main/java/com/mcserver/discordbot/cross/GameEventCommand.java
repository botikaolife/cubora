package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.admin.Tier;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.game.gameevent.EventStore;
import com.mcserver.discordbot.game.gameevent.EventType;
import com.mcserver.discordbot.game.gameevent.EventsModule;
import com.mcserver.discordbot.game.gameevent.GameEvent;
import com.mcserver.discordbot.game.gameevent.GameEvent.Status;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.interactions.components.ActionRow;
import net.dv8tion.jda.api.interactions.components.buttons.Button;
import net.dv8tion.jda.api.requests.ErrorResponse;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Minecraft events on Discord: {@code /gameevent}, and one message per event with buttons to join or leave, kept up to
 * date and followed by the result. Minecraft decides everything; signing up needs a linked account.
 */
public final class GameEventCommand implements CrossCommand, SlashCapable, Interactions.Handler {

    public static final String KEY = "gameevent";
    static final String CHANNEL = "eventcast.channel";
    static final String MINECRAFT_MODULE = "gameevents";

    private final CrossContext ctx;
    private final EventPostStore posts;
    private final EventStore events;

    public GameEventCommand(CrossContext ctx, EventPostStore posts, EventStore events) {
        this.ctx = ctx;
        this.posts = posts;
        this.events = events;
    }

    @Override public String getName() { return "gameevent"; }
    @Override public String getDescription() { return "Minecraft server events: see them, join and look at results"; }
    @Override public String getUsage() { return "/gameevent <list|join|leave|top|results|setup|off>"; }
    @Override public String getExample() { return "/gameevent join event:12"; }

    @Override
    public CommandData getSlashData() {
        OptionData event = new OptionData(OptionType.INTEGER, "event", "The number from /gameevent list", true).setRequiredRange(1, 999_999_999);
        return Commands.slash("gameevent", getDescription()).addSubcommands(
                new SubcommandData("list", "Show planned and running events"),
                new SubcommandData("join", "Sign your linked player up").addOptions(event),
                new SubcommandData("leave", "Take your sign-up back").addOptions(event),
                new SubcommandData("top", "Show who is ahead or who won").addOptions(event),
                new SubcommandData("results", "Show the latest results"),
                new SubcommandData("setup", "Post events and results in a channel (admins)").addOptions(
                        new OptionData(OptionType.CHANNEL, "channel", "Where to post", true).setChannelTypes(ChannelType.TEXT)),
                new SubcommandData("off", "Stop posting events (admins)"));
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = ctx.guildOf(event, CrossModules.EVENTCAST);
        if (guild == null) return;
        String sub = event.getSubcommandName() == null ? "list" : event.getSubcommandName();
        long id = event.getOption("event", 0L, OptionMapping::getAsLong);
        switch (sub) {
            case "setup", "off" -> {
                if (!ctx.tier(event.getMember()).atLeast(Tier.ADMIN)) Interactions.reply(event, CrossContext.needs(Tier.ADMIN));
                else if (sub.equals("setup")) setup(event, guild);
                else {
                    ctx.config.set(guild.getId(), CHANNEL, "");
                    ctx.audit(guild, event.getUser(), "eventcast.off", "", "");
                    Interactions.reply(event, "Minecraft events are no longer posted here. Messages that are already there stay.");
                }
            }
            case "join", "leave" -> ctx.answer(event, () -> CrossContext.Reply.of(sign(event.getUser().getId(), id, sub.equals("join"))));
            case "top" -> ctx.answer(event, () -> {
                GameEvent e = events.find(id);
                if (e == null) return CrossContext.Reply.of("There is no event with that number.");
                String top = GameEventText.top(e, 10);
                return CrossContext.Reply.of(EmbedUtil.base().setTitle(e.title).setDescription(top.isEmpty() ? "Nobody has a place yet." : top).build());
            });
            case "results" -> ctx.answer(event, () -> list(events.past(8), "No event is over yet."));
            default -> ctx.answer(event, () -> off() ? CrossContext.Reply.of("Events are switched off on the Minecraft server.") : list(events.open(), "No events are planned."));
        }
    }

    private boolean off() {
        return !ctx.running(MINECRAFT_MODULE);
    }

    private static CrossContext.Reply list(List<GameEvent> all, String none) {
        if (all.isEmpty()) return CrossContext.Reply.of(none);
        StringBuilder sb = new StringBuilder();
        for (GameEvent e : all) {
            sb.append("`#").append(e.id).append("` **").append(GameEventText.plain(e.title)).append("** ").append(e.type.label).append(", ").append(switch (e.status) {
                case SCHEDULED -> "<t:" + e.startsAt + ":R>, " + e.entries.size() + " signed up";
                case RUNNING -> "on now, " + e.entries.size() + " taking part";
                case DONE -> "<t:" + e.endedAt + ":d>: " + GameEventText.plain(e.result);
                case CANCELLED -> "called off: " + GameEventText.plain(e.result);
            }).append('\n');
        }
        return CrossContext.Reply.of(sb.toString());
    }

    /** Signs the linked player up or off. Waits for the Minecraft main thread; every rule is checked there, now. */
    private String sign(String discordId, long id, boolean join) {
        if (off()) return "Events are switched off on the Minecraft server.";
        CrossContext.Person p = ctx.byDiscord(discordId);
        if (p == null) return "Your account isn't linked. Use `/link` to connect your Minecraft account.";
        if (join && ctx.running("moderation") && ctx.game.sanctions().activeBan(p.uuid(), CrossContext.now()) != null) return "You are banned from the Minecraft server.";
        return ctx.bridge.callSyncBlocking(() -> {
            if (!join) return ctx.game.gameEvents().signOff(id, p.uuid());
            Player online = Bukkit.getPlayer(p.uuid()); // a permission can only be read while the player is online
            if (online != null && !online.hasPermission(EventsModule.JOIN)) return "You don't have permission to take part in events.";
            return ctx.game.gameEvents().signUp(id, p.uuid(), p.name());
        });
    }

    @Override
    public void button(ButtonInteractionEvent event, String[] args) {
        if (args.length < 2 || !args[1].matches("\\d{1,9}")) return;
        long id = Long.parseLong(args[1]);
        ctx.answer(event, () -> CrossContext.Reply.of(sign(event.getUser().getId(), id, args[0].equals("join"))));
    }

    // ---- the messages

    private static String problem(TextChannel channel) {
        if (channel == null) return "that text channel doesn't exist";
        if (!channel.canTalk()) return "I can't write there";
        return channel.getGuild().getSelfMember().hasPermission(channel, Permission.MESSAGE_EMBED_LINKS) ? null : "I need the Embed Links permission there";
    }

    private void setup(SlashCommandInteractionEvent event, Guild guild) {
        TextChannel channel = event.getOption("channel", OptionMapping::getAsChannel) instanceof TextChannel t ? t : null;
        String problem = problem(channel);
        if (problem != null) {
            Interactions.reply(event, "Can't post there: " + problem + ".");
            return;
        }
        ctx.config.set(guild.getId(), CHANNEL, channel.getId());
        ctx.audit(guild, event.getUser(), "eventcast.setup", "#" + channel.getName(), "");
        ctx.tasks.later(0, this::tick);
        Interactions.reply(event, "Minecraft events and their results are posted in " + channel.getAsMention() + "."
                + (off() ? " Events are still switched off in Minecraft: `/settings set gameevents.enabled on`." : ""));
    }

    /** Timer task: posts new events, updates changed ones and announces results. */
    public synchronized void tick() {
        JDA jda = ctx.connected();
        if (jda == null) return;
        List<GameEvent> open = null;
        for (Guild guild : jda.getGuilds()) {
            String channelId = ctx.config.id(guild.getId(), CHANNEL);
            if (channelId.isEmpty() || !ctx.modules.isOn(guild.getId(), CrossModules.EVENTCAST)) continue;
            if (open == null) open = events.open();
            TextChannel channel = guild.getTextChannelById(channelId);
            if (problem(channel) != null) continue;
            Map<Long, EventPostStore.Post> known = new HashMap<>();
            for (EventPostStore.Post p : posts.posts(guild.getId())) known.put(p.eventId(), p);
            for (GameEvent e : open) {
                EventPostStore.Post p = known.remove(e.id);
                if (p != null) update(guild, p, e);
                else if (!off()) post(channel, e);
            }
            for (EventPostStore.Post p : known.values()) result(guild, channel, p, events.find(p.eventId()));
        }
    }

    private MessageEmbed embed(GameEvent e) {
        return EmbedUtil.base().setTitle(e.title).setDescription(GameEventText.body(e, ctx.game.config().currencySymbol())).setFooter("Event #" + e.id).build();
    }

    private static List<ActionRow> buttons(GameEvent e) {
        boolean join = e.status == Status.SCHEDULED || e.status == Status.RUNNING && e.type != EventType.TOURNAMENT;
        if (!join) return List.of();
        Button in = Button.success(Interactions.id(KEY, "join", e.id), "Join");
        return List.of(e.status == Status.SCHEDULED ? ActionRow.of(in, Button.secondary(Interactions.id(KEY, "leave", e.id), "Leave")) : ActionRow.of(in));
    }

    private String shown(GameEvent e) {
        return e.status + "\n" + e.title + "\n" + GameEventText.body(e, ctx.game.config().currencySymbol());
    }

    private void post(TextChannel channel, GameEvent e) {
        try {
            Message m = channel.sendMessageEmbeds(embed(e)).setComponents(buttons(e)).setAllowedMentions(List.<Message.MentionType>of()).complete();
            posts.save(new EventPostStore.Post(channel.getGuild().getId(), e.id, channel.getId(), m.getId(), shown(e)));
        } catch (RuntimeException ex) {
            ctx.warn.accept("Could not post event #" + e.id + " on Discord: " + ex.getMessage());
        }
    }

    private void update(Guild guild, EventPostStore.Post p, GameEvent e) {
        String shown = shown(e);
        if (shown.equals(p.shown())) return;
        TextChannel channel = guild.getTextChannelById(p.channelId());
        try {
            if (channel != null) channel.editMessageEmbedsById(p.messageId(), embed(e)).setComponents(buttons(e)).complete();
        } catch (ErrorResponseException ex) {
            // Staff deleted the message: it is not posted a second time.
            if (ex.getErrorResponse() != ErrorResponse.UNKNOWN_MESSAGE) return;
        } catch (RuntimeException ex) {
            return; // tried again at the next tick
        }
        posts.save(new EventPostStore.Post(p.guildId(), p.eventId(), p.channelId(), p.messageId(), shown));
    }

    private void result(Guild guild, TextChannel channel, EventPostStore.Post p, GameEvent e) {
        posts.remove(p.guildId(), p.eventId()); // first, so a result is never announced twice
        if (e == null) return;
        update(guild, p, e);
        posts.remove(p.guildId(), p.eventId());
        String title = "**" + GameEventText.plain(e.title) + "**";
        String text = e.status == Status.DONE ? "🏁 " + title + " is over. " + GameEventText.plain(e.result) + "." : title + " was called off: " + GameEventText.plain(e.result) + ".";
        channel.sendMessage(CrossContext.clip(text, 1900)).setAllowedMentions(List.<Message.MentionType>of()).queue(ok -> { }, err -> { });
    }
}
