package com.mcserver.discordbot.guild.events;

import net.dv8tion.jda.api.components.actionrow.ActionRow;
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
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.components.buttons.Button;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Community events: staff schedule one in the server's time zone; members answer Going, Maybe or Not going with
 * buttons; the people going are reminded in the event channel shortly before it starts. Times are shown with
 * Discord timestamps, so every member sees them in their own time zone.
 */
public class EventCommand implements BotCommand, SlashCapable, Interactions.Handler {

    public static final String MODULE = "events";
    public static final String KEY = "event";
    public static final String REMINDER_MINUTES = "events.reminder-minutes";

    private final EventStore store;
    private final GuildConfig config;
    private final GuildModules modules;
    private final DiscordAudit audit;
    private final Supplier<JDA> jda;

    public EventCommand(EventStore store, GuildConfig config, GuildModules modules, DiscordAudit audit, Supplier<JDA> jda) {
        this.store = store;
        this.config = config;
        this.modules = modules;
        this.audit = audit;
        this.jda = jda;
    }

    @Override public String getName() { return "event"; }
    @Override public String getDescription() { return "Schedule community events with RSVPs and reminders"; }
    @Override public String getUsage() { return "/event <create|cancel|list|attendees|settings>"; }
    @Override public String getExample() { return "/event create title:Build contest when:2026-12-28 18:00"; }
    @Override public String getCategory() { return "Community"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        event.replyPrivate("Please use the slash command: " + getUsage());
    }

    @Override
    public CommandData getSlashData() {
        OptionData id = new OptionData(OptionType.INTEGER, "id", "Event number from /event list", true).setMinValue(1);
        return Commands.slash("event", "Schedule community events with RSVPs and reminders").addSubcommands(
                new SubcommandData("create", "Schedule an event").addOptions(
                        new OptionData(OptionType.STRING, "title", "Event name", true).setMaxLength(200),
                        new OptionData(OptionType.STRING, "when", "2026-12-25 18:00, 18:00 or in 2h (server time zone)", true),
                        new OptionData(OptionType.STRING, "description", "What it is about", false).setMaxLength(1500),
                        new OptionData(OptionType.CHANNEL, "channel", "Where to post it (default: here)", false)),
                new SubcommandData("cancel", "Cancel an event").addOptions(id),
                new SubcommandData("list", "Show upcoming events"),
                new SubcommandData("attendees", "Show who answered").addOptions(id),
                new SubcommandData("settings", "Time zone and reminder lead time").addOptions(
                        new OptionData(OptionType.STRING, "timezone", "Like Europe/Berlin or America/New_York", false),
                        new OptionData(OptionType.INTEGER, "reminder_minutes", "Minutes before start to remind (0 = off)", false)
                                .setRequiredRange(0, 1440)));
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = event.getGuild();
        if (guild == null) return;
        String g = guild.getId();
        long now = System.currentTimeMillis() / 1000;
        String sub = event.getSubcommandName() == null ? "list" : event.getSubcommandName();
        if (sub.equals("list")) {
            StringBuilder sb = new StringBuilder();
            for (EventStore.Event e : store.upcoming(g, now)) {
                sb.append("#").append(e.id()).append(" **").append(e.title()).append("** <t:").append(e.startsAt()).append(":F>")
                        .append(" (").append(store.counts(e.id()).get(EventStore.Answer.GOING)).append(" going)\n");
            }
            Interactions.reply(event, sb.isEmpty() ? "No upcoming events." : sb.toString());
            return;
        }
        if (!Staff.isStaff(event.getMember(), config)) {
            Interactions.reply(event, "Only staff can manage events.");
            return;
        }
        switch (sub) {
            case "create" -> create(event, guild, now);
            case "settings" -> {
                if (!Staff.isManager(event.getMember())) {
                    Interactions.reply(event, "You need the Manage Server permission to change event settings.");
                    return;
                }
                String zone = event.getOption("timezone", OptionMapping::getAsString);
                if (zone != null) {
                    if (!EventTime.validZone(zone)) {
                        Interactions.reply(event, "I don't know that time zone. Use a name like Europe/Berlin or UTC.");
                        return;
                    }
                    config.set(g, EventTime.ZONE, zone.trim());
                }
                Long minutes = event.getOption("reminder_minutes", OptionMapping::getAsLong);
                if (minutes != null) config.set(g, REMINDER_MINUTES, String.valueOf(minutes));
                audit.record(g, event.getUser().getId(), "events.settings", "", zone == null ? "" : zone);
                Interactions.reply(event, "Time zone: " + EventTime.zone(config.text(g, EventTime.ZONE, "UTC"))
                        + "\nReminder: " + lead(g) / 60 + " minutes before the start (0 = off)");
            }
            default -> {
                EventStore.Event e = store.find(g, event.getOption("id", 0L, OptionMapping::getAsLong));
                if (e == null) {
                    Interactions.reply(event, "There is no event with that number here.");
                    return;
                }
                if (sub.equals("cancel")) {
                    if (!store.cancel(e.id())) {
                        Interactions.reply(event, "That event isn't scheduled.");
                        return;
                    }
                    audit.record(g, event.getUser().getId(), "event.cancel", "#" + e.id(), e.title());
                    TextChannel channel = guild.getTextChannelById(e.channelId());
                    if (channel != null && e.messageId() != null) {
                        channel.editMessageEmbedsById(e.messageId(), EmbedUtil.base().setTitle("📅 " + e.title() + " (cancelled)")
                                .setDescription("This event was cancelled.").build()).setComponents(Collections.emptyList()).queue(ok -> { }, err -> { });
                    }
                    Interactions.reply(event, "Cancelled event #" + e.id() + ".");
                } else {
                    StringBuilder sb = new StringBuilder();
                    for (EventStore.Answer a : EventStore.Answer.values()) {
                        List<String> ids = store.withAnswer(e.id(), a);
                        sb.append("**").append(label(a)).append("** (").append(ids.size()).append("): ")
                                .append(ids.isEmpty() ? "-" : ids.stream().limit(40).map(i -> "<@" + i + ">").collect(Collectors.joining(" ")))
                                .append('\n');
                    }
                    Interactions.reply(event, sb.toString());
                }
            }
        }
    }

    private void create(SlashCommandInteractionEvent event, Guild guild, long now) {
        String g = guild.getId();
        long startsAt = EventTime.parse(event.getOption("when", OptionMapping::getAsString),
                EventTime.zone(config.text(g, EventTime.ZONE, "UTC")), now);
        String problem = EventTime.problem(startsAt, now);
        if (problem != null) {
            Interactions.reply(event, problem);
            return;
        }
        GuildChannel picked = event.getOption("channel", OptionMapping::getAsChannel);
        TextChannel channel = picked instanceof TextChannel t ? t : event.getChannel() instanceof TextChannel t2 ? t2 : null;
        if (channel == null || !channel.canTalk()) {
            Interactions.reply(event, "I can't post in that channel.");
            return;
        }
        String title = event.getOption("title", OptionMapping::getAsString);
        String description = event.getOption("description", "", OptionMapping::getAsString);
        long id = store.create(g, channel.getId(), event.getUser().getId(), title, description, startsAt);
        EventStore.Event e = store.find(g, id);
        channel.sendMessageEmbeds(card(e).build()).setComponents(ActionRow.of(buttons(id)))
                .queue(msg -> {
                    store.setMessage(id, msg.getId());
                    audit.record(g, event.getUser().getId(), "event.create", "#" + id, title);
                    Interactions.reply(event, "Event #" + id + " posted in " + channel.getAsMention() + ".");
                }, err -> {
                    store.cancel(id);
                    Interactions.reply(event, "Couldn't post the event: " + err.getMessage());
                });
    }

    private static List<Button> buttons(long id) {
        return List.of(Button.success(Interactions.id(KEY, "rsvp", id, "GOING"), "Going"),
                Button.secondary(Interactions.id(KEY, "rsvp", id, "MAYBE"), "Maybe"),
                Button.danger(Interactions.id(KEY, "rsvp", id, "NO"), "Not going"));
    }

    /** Redraws the posted card after an answer from Minecraft. Best effort. */
    public void refresh(long eventId) {
        JDA current = jda.get();
        EventStore.Event e = store.find(eventId);
        if (current == null || e == null || e.messageId() == null || !e.scheduled()) return;
        Guild guild = current.getGuildById(e.guildId());
        TextChannel channel = guild == null ? null : guild.getTextChannelById(e.channelId());
        if (channel != null) channel.editMessageEmbedsById(e.messageId(), card(e).build()).queue(ok -> { }, err -> { });
    }

    private EmbedBuilder card(EventStore.Event e) {
        Map<EventStore.Answer, Integer> counts = store.counts(e.id());
        return EmbedUtil.base().setTitle("📅 " + e.title())
                .setDescription((e.description().isEmpty() ? "" : e.description() + "\n\n")
                        + "Starts <t:" + e.startsAt() + ":F> (<t:" + e.startsAt() + ":R>)\nHosted by <@" + e.hostId() + ">")
                .addField("Going", String.valueOf(counts.get(EventStore.Answer.GOING)), true)
                .addField("Maybe", String.valueOf(counts.get(EventStore.Answer.MAYBE)), true)
                .addField("Not going", String.valueOf(counts.get(EventStore.Answer.NO)), true)
                .setFooter("Event #" + e.id());
    }

    private static String label(EventStore.Answer a) {
        return switch (a) {
            case GOING -> "Going";
            case MAYBE -> "Maybe";
            case NO -> "Not going";
        };
    }

    private long lead(String guildId) {
        return config.number(guildId, REMINDER_MINUTES, 15, 0, 1440) * 60;
    }

    @Override
    public void button(ButtonInteractionEvent event, String[] args) {
        Guild guild = event.getGuild();
        if (guild == null || args.length < 3) return;
        EventStore.Event e;
        EventStore.Answer answer;
        try {
            e = store.find(guild.getId(), Long.parseLong(args[1]));
            answer = EventStore.Answer.valueOf(args[2]);
        } catch (IllegalArgumentException ex) {
            return;
        }
        if (e == null || !e.scheduled() || e.startsAt() <= System.currentTimeMillis() / 1000) {
            Interactions.reply(event, "This event is over or was cancelled.");
            return;
        }
        store.rsvp(e.id(), event.getUser().getId(), answer);
        event.editMessageEmbeds(card(e).build()).queue(ok -> { }, err -> { });
        event.getHook().sendMessage("Saved: " + label(answer) + ".").setEphemeral(true).queue(ok -> { }, err -> { });
    }

    /** Timer task: sends due reminders, once each. */
    public void tick() {
        JDA current = jda.get();
        if (current == null || current.getStatus() != JDA.Status.CONNECTED) return;
        long now = System.currentTimeMillis() / 1000;
        for (EventStore.Event e : store.dueReminders(now, 1440 * 60)) {
            long lead = lead(e.guildId());
            if (lead <= 0 || e.startsAt() - lead > now || !modules.isOn(e.guildId(), MODULE)) continue;
            if (!store.markReminded(e.id())) continue;
            Guild guild = current.getGuildById(e.guildId());
            TextChannel channel = guild == null ? null : guild.getTextChannelById(e.channelId());
            if (channel == null || !channel.canTalk()) continue;
            List<String> going = store.withAnswer(e.id(), EventStore.Answer.GOING);
            String pings = going.stream().limit(50).map(i -> "<@" + i + ">").collect(Collectors.joining(" "));
            channel.sendMessage("⏰ **" + e.title() + "** starts <t:" + e.startsAt() + ":R>!" + (pings.isEmpty() ? "" : "\n" + pings))
                    .setAllowedMentions(EnumSet.of(Message.MentionType.USER)).queue(ok -> { }, err -> { });
        }
    }
}
