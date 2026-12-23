package com.mcserver.discordbot.guild.tickets;

import net.dv8tion.jda.api.components.actionrow.ActionRow;
import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.commands.ReplyPolicy;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.guild.DiscordAudit;
import com.mcserver.discordbot.guild.GuildConfig;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.guild.Staff;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.utils.FileUpload;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The staff side of the ticket desk: post a panel, set the form and topics, the transcript channel, retention and
 * ratings; assign a ticket, let members in or out, fetch a transcript and see the numbers. Settings need Manage
 * Server; ticket work needs a staff role. Members keep using {@code /ticket open} and {@code /ticket close}.
 */
public class TicketsCommand implements BotCommand, SlashCapable {

    private final TicketDesk desk;
    private final GuildConfig config;
    private final DiscordAudit audit;

    public TicketsCommand(TicketDesk desk, GuildConfig config, DiscordAudit audit) {
        this.desk = desk;
        this.config = config;
        this.audit = audit;
    }

    @Override public String getName() { return "tickets"; }
    @Override public String getDescription() { return "Ticket desk for staff: panels, forms, assignment, transcripts and ratings"; }
    @Override public String getUsage() { return "/tickets <panel|form|topics|transcripts|retention|ratings|assign|add|remove|transcript|stats>"; }
    @Override public String getExample() { return "/tickets form questions:What happened? | Your Minecraft name"; }
    @Override public String getCategory() { return "Utility"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        event.replyPrivate("Please use the slash command: /tickets");
    }

    @Override
    public CommandData getSlashData() {
        return Commands.slash("tickets", "Ticket desk for staff: panels, forms, assignment, transcripts and ratings").addSubcommands(
                new SubcommandData("panel", "Post a panel with a button per ticket topic").addOptions(
                        new OptionData(OptionType.CHANNEL, "channel", "Where to post (default: here)", false),
                        new OptionData(OptionType.STRING, "title", "Panel title", false).setMaxLength(100)),
                new SubcommandData("form", "Set the questions asked when a ticket opens (up to 5, separated by |)").addOptions(
                        new OptionData(OptionType.STRING, "questions", "Questions separated by | (empty = default)", false)),
                new SubcommandData("topics", "Set the ticket topics shown as panel buttons (up to 5, separated by |)").addOptions(
                        new OptionData(OptionType.STRING, "topics", "Topics separated by | (empty = one Support button)", false)),
                new SubcommandData("transcripts", "Where closed-ticket transcripts are posted").addOptions(
                        new OptionData(OptionType.CHANNEL, "channel", "The channel (leave out to stop posting)", false)),
                new SubcommandData("retention", "How long stored transcripts are kept").addOptions(
                        new OptionData(OptionType.INTEGER, "days", "Days (0 = keep forever)", true).setRequiredRange(0, 3650)),
                new SubcommandData("ratings", "Ask openers to rate their closed ticket").addOptions(
                        new OptionData(OptionType.BOOLEAN, "on", "On or off", true)),
                new SubcommandData("assign", "Assign this ticket to a staff member").addOptions(
                        new OptionData(OptionType.USER, "staff", "The staff member", true)),
                new SubcommandData("add", "Let a member into this ticket").addOptions(
                        new OptionData(OptionType.USER, "user", "The member", true)),
                new SubcommandData("remove", "Take a member out of this ticket").addOptions(
                        new OptionData(OptionType.USER, "user", "The member", true)),
                new SubcommandData("transcript", "Get the transcript of a closed ticket").addOptions(
                        new OptionData(OptionType.INTEGER, "id", "Ticket number", true).setMinValue(1)),
                new SubcommandData("stats", "Open and closed tickets and the average rating"));
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = event.getGuild();
        Member member = event.getMember();
        if (guild == null || member == null) return;
        String sub = event.getSubcommandName() == null ? "stats" : event.getSubcommandName();
        boolean settings = List.of("panel", "form", "topics", "transcripts", "retention", "ratings").contains(sub);
        if (settings && !Staff.isManager(member)) {
            Interactions.reply(event, "You need the Manage Server permission to change the ticket desk.");
            return;
        }
        if (!settings && !List.of("add", "remove").contains(sub) && !Staff.isStaff(member, config)) {
            Interactions.reply(event, "Only staff can do that.");
            return;
        }
        String g = guild.getId();
        switch (sub) {
            case "panel" -> panel(event, guild);
            case "form" -> {
                List<String> qs = split(event.getOption("questions", "", OptionMapping::getAsString));
                config.setList(g, TicketDesk.FORM, TicketForm.questions(qs.isEmpty() ? List.of() : qs));
                if (qs.isEmpty()) config.set(g, TicketDesk.FORM, "");
                audit.record(g, member.getId(), "tickets.form", "", String.join(" | ", qs));
                Interactions.reply(event, "Ticket form: " + String.join(" / ", TicketForm.questions(config.list(g, TicketDesk.FORM))));
            }
            case "topics" -> {
                List<String> ts = split(event.getOption("topics", "", OptionMapping::getAsString));
                if (ts.isEmpty()) config.set(g, TicketDesk.TOPICS, "");
                else config.setList(g, TicketDesk.TOPICS, TicketForm.topics(ts));
                audit.record(g, member.getId(), "tickets.topics", "", String.join(" | ", ts));
                Interactions.reply(event, "Ticket topics: " + String.join(", ", TicketForm.topics(config.list(g, TicketDesk.TOPICS)))
                        + ". Post the panel again with /tickets panel to show them.");
            }
            case "transcripts" -> {
                GuildChannel ch = event.getOption("channel", OptionMapping::getAsChannel);
                if (ch != null && !(ch instanceof TextChannel t && t.canTalk())) {
                    Interactions.reply(event, "Please pick a text channel I can post in.");
                    return;
                }
                config.set(g, TicketDesk.TRANSCRIPT_CHANNEL, ch == null ? "" : ch.getId());
                audit.record(g, member.getId(), "tickets.transcripts", ch == null ? "" : ch.getId(), "");
                Interactions.reply(event, ch == null ? "Transcripts are stored but not posted." : "Transcripts will be posted in " + ch.getAsMention() + ".");
            }
            case "retention" -> {
                long days = event.getOption("days", 30L, OptionMapping::getAsLong);
                config.set(g, TicketDesk.RETENTION_DAYS, String.valueOf(days));
                audit.record(g, member.getId(), "tickets.retention", "", days + " days");
                Interactions.reply(event, days == 0 ? "Transcripts are kept forever." : "Transcripts are removed " + days + " days after a ticket closes.");
            }
            case "ratings" -> {
                boolean on = Boolean.TRUE.equals(event.getOption("on", OptionMapping::getAsBoolean));
                config.setFlag(g, TicketDesk.RATINGS, on);
                audit.record(g, member.getId(), "tickets.ratings", "", on ? "on" : "off");
                Interactions.reply(event, on ? "Openers will be asked to rate closed tickets." : "No more rating requests.");
            }
            case "assign", "add", "remove" -> {
                if (!(event.getChannel() instanceof TextChannel channel)) {
                    Interactions.reply(event, "Run this inside the ticket channel.");
                    return;
                }
                Member target = event.getOption(sub.equals("assign") ? "staff" : "user", OptionMapping::getAsMember);
                if (target == null) {
                    Interactions.reply(event, "That person isn't in this server.");
                    return;
                }
                String problem = sub.equals("assign") ? desk.assign(channel, member, target) : desk.member(channel, member, target, sub.equals("add"));
                if (problem != null) {
                    Interactions.reply(event, problem);
                    return;
                }
                event.reply(switch (sub) {
                    case "assign" -> "This ticket is now assigned to " + target.getAsMention() + ".";
                    case "add" -> target.getAsMention() + " was added to this ticket.";
                    default -> target.getEffectiveName() + " was removed from this ticket.";
                }).queue();
            }
            case "transcript" -> {
                long id = event.getOption("id", 0L, OptionMapping::getAsLong);
                String text = desk.store().transcript(g, id);
                if (text == null) {
                    Interactions.reply(event, "Ticket #" + id + " has no stored transcript (still open, never saved, or removed by retention).");
                    return;
                }
                audit.record(g, member.getId(), "tickets.transcript", "#" + id, "viewed");
                event.reply("Transcript of ticket #" + id)
                        .addFiles(FileUpload.fromData(text.getBytes(StandardCharsets.UTF_8), "transcript-" + id + ".txt"))
                        .setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.PERSONAL_RESULT)).queue();
            }
            default -> {
                TicketStore.Stats s = desk.store().stats(g);
                StringBuilder open = new StringBuilder();
                for (TicketStore.Ticket t : desk.store().openIn(g)) {
                    if (open.length() > 900) break;
                    open.append("#").append(t.id()).append(" <#").append(t.channelId()).append("> ").append(t.topic())
                            .append(t.claimedBy() != null ? " (claimed by <@" + t.claimedBy() + ">)" : " (unclaimed)").append('\n');
                }
                event.replyEmbeds(EmbedUtil.base().setTitle("Tickets")
                                .addField("Open", String.valueOf(s.open()), true)
                                .addField("Closed", String.valueOf(s.closed()), true)
                                .addField("Rating", s.ratings() == 0 ? "no ratings yet"
                                        : String.format("%.1f ⭐ from %d", s.averageRating(), s.ratings()), true)
                                .addField("Waiting", open.isEmpty() ? "none" : open.toString(), false).build())
                        .setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.PERSONAL_RESULT)).queue();
            }
        }
    }

    private void panel(SlashCommandInteractionEvent event, Guild guild) {
        GuildChannel picked = event.getOption("channel", OptionMapping::getAsChannel);
        TextChannel channel = picked instanceof TextChannel t ? t : event.getChannel() instanceof TextChannel t2 ? t2 : null;
        if (channel == null || !channel.canTalk()) {
            Interactions.reply(event, "I can't post in that channel.");
            return;
        }
        List<String> topics = TicketForm.topics(config.list(guild.getId(), TicketDesk.TOPICS));
        List<Button> buttons = new ArrayList<>();
        for (int i = 0; i < topics.size(); i++) {
            buttons.add(Button.primary(Interactions.id(TicketDesk.KEY, "panel", i), topics.get(i)));
        }
        String title = event.getOption("title", "Need help?", OptionMapping::getAsString);
        channel.sendMessageEmbeds(EmbedUtil.base().setTitle(title)
                        .setDescription("Press a button to open a private ticket. Only you and the staff can see it.").build())
                .setComponents(ActionRow.of(buttons))
                .queue(ok -> {
                    audit.record(guild.getId(), event.getUser().getId(), "tickets.panel", channel.getId(), "");
                    Interactions.reply(event, "Ticket panel posted in " + channel.getAsMention() + ".");
                }, err -> Interactions.reply(event, "Couldn't post the panel: " + err.getMessage()));
    }

    private static List<String> split(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        return Arrays.stream(raw.split("\\|")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }
}
