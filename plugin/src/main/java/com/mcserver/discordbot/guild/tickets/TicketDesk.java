package com.mcserver.discordbot.guild.tickets;

import net.dv8tion.jda.api.components.label.Label;
import com.mcserver.discordbot.guild.DiscordAudit;
import com.mcserver.discordbot.guild.GuildConfig;
import com.mcserver.discordbot.guild.GuildModules;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.guild.Staff;
import com.mcserver.discordbot.support.SupportService;
import com.mcserver.discordbot.support.TicketRules;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.modals.Modal;
import net.dv8tion.jda.api.requests.restaction.ChannelAction;
import net.dv8tion.jda.api.utils.FileUpload;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Everything a ticket does: open (from {@code /ticket open} or a panel form), claim, assign, add a member, close with
 * a transcript, and the opener's rating. One path for both the old command and the new panel, so a ticket behaves the
 * same however it was opened. Transcripts, ratings, claims and panels belong to the tickets module; with the module
 * off in a server, tickets still open and close as they always did.
 */
public class TicketDesk implements Interactions.Handler {

    public static final String MODULE = "tickets";
    public static final String KEY = "ticket";
    public static final String FORM = "tickets.form";
    public static final String TOPICS = "tickets.topics";
    public static final String TRANSCRIPT_CHANNEL = "tickets.transcript-channel-id";
    public static final String RETENTION_DAYS = "tickets.retention-days";
    public static final String RATINGS = "tickets.ratings";
    /** Messages read into a transcript. */
    public static final int TRANSCRIPT_LIMIT = 1000;

    private final TicketStore store;
    private final SupportService support;
    private final GuildConfig config;
    private final GuildModules modules;
    private final DiscordAudit audit;
    private final Function<String, String> categoryId;

    public TicketDesk(TicketStore store, SupportService support, GuildConfig config, GuildModules modules, DiscordAudit audit,
                      Function<String, String> categoryId) {
        this.store = store;
        this.support = support;
        this.config = config;
        this.modules = modules;
        this.audit = audit;
        this.categoryId = categoryId;
    }

    public TicketStore store() {
        return store;
    }

    private boolean deskOn(Guild guild) {
        return modules.isOn(guild.getId(), MODULE);
    }

    // ---- opening ----

    /** Opens a ticket channel. {@code reply} gets one message for the person who asked. */
    public void open(Guild guild, Member author, String topic, String answers, Consumer<String> reply) {
        SupportService.Verdict verdict = support.ticketReason(answers);
        if (!verdict.ok()) {
            reply.accept(verdict.error());
            return;
        }
        openChannel(guild, author, topic, TicketForm.escape(verdict.text()), reply);
    }

    /** Opens the channel for text that is already checked (a reason, or the answers of a form). */
    private void openChannel(Guild guild, Member author, String topic, String text, Consumer<String> reply) {
        String id = categoryId.apply(guild.getId());
        Category category = id != null && !id.isBlank() ? guild.getCategoryById(id) : null;
        String authorId = author.getId();
        int openByMember = (int) guild.getTextChannels().stream()
                .filter(c -> TicketRules.ownerOf(c.getTopic()).filter(authorId::equals).isPresent()).count();
        String refusal = support.refuseTicket(guild.getId(), openByMember, category != null ? category.getChannels().size() : 0, category != null);
        if (refusal != null) {
            reply.accept(refusal);
            return;
        }
        ChannelAction<TextChannel> action = guild.createTextChannel(TicketRules.channelName(author.getUser().getName(), authorId))
                .setTopic(TicketRules.topicFor(authorId))
                .addMemberPermissionOverride(author.getIdLong(), EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND,
                        Permission.MESSAGE_HISTORY, Permission.MESSAGE_ATTACH_FILES), EnumSet.noneOf(Permission.class))
                .addMemberPermissionOverride(guild.getSelfMember().getIdLong(), EnumSet.of(Permission.VIEW_CHANNEL,
                        Permission.MESSAGE_SEND, Permission.MESSAGE_HISTORY, Permission.MESSAGE_EMBED_LINKS), EnumSet.noneOf(Permission.class))
                .addRolePermissionOverride(guild.getPublicRole().getIdLong(), EnumSet.noneOf(Permission.class), EnumSet.of(Permission.VIEW_CHANNEL));
        List<Role> staffRoles = new ArrayList<>();
        for (String roleId : Staff.staffRoleIds(guild.getId(), config)) {
            Role role = guild.getRoleById(roleId);
            if (role == null) continue;
            staffRoles.add(role);
            action = action.addRolePermissionOverride(role.getIdLong(), EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND,
                    Permission.MESSAGE_HISTORY), EnumSet.noneOf(Permission.class));
        }
        if (category != null) action = action.setParent(category);
        action.queue(channel -> {
            long ticketId = store.create(guild.getId(), channel.getId(), authorId, topic, text, now());
            String body = text.length() > 3800 ? text.substring(0, 3800) : text;
            EmbedBuilder embed = EmbedUtil.base().setTitle("🎫 Ticket #" + ticketId + " · " + topic)
                    .setDescription("Hi " + author.getAsMention() + "! The staff will answer you here. Add anything that helps, pictures too.\n\n"
                            + "**What you wrote**\n" + body)
                    .setFooter("Only you and the staff see this. Close it with the button or /ticket close.");
            String pings = author.getAsMention() + staffRoles.stream().map(r -> " " + r.getAsMention()).reduce("", String::concat);
            var send = channel.sendMessage(pings).addEmbeds(embed.build())
                    .setAllowedMentions(EnumSet.of(Message.MentionType.USER, Message.MentionType.ROLE));
            if (deskOn(guild)) {
                send = send.setComponents(ActionRow.of(Button.primary(Interactions.id(KEY, "claim", ticketId), "🙋 Claim"),
                        Button.danger(Interactions.id(KEY, "close", ticketId), "🔒 Close")));
            }
            send.queue(ok -> { }, err -> { });
            reply.accept("Opened your ticket: " + channel.getAsMention());
        }, error -> reply.accept("Couldn't create the ticket channel: " + error.getMessage() + " (the bot needs Manage Channels)."));
    }

    /** The buttons of a ticket panel, one for each topic. @param topics as stored under {@link #TOPICS} */
    public static ActionRow buttons(String topics) {
        List<String> names = TicketForm.topics(List.of(topics.split("\\|")));
        List<Button> buttons = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) buttons.add(Button.primary(Interactions.id(KEY, "panel", i), names.get(i)));
        return ActionRow.of(buttons);
    }

    /** The form a ticket opens with: what the topic asks. */
    Modal form(Guild guild, String topic) {
        List<TicketForm.Field> fields = TicketForm.fields(topic, config.list(guild.getId(), FORM));
        List<String> topics = TicketForm.topics(config.list(guild.getId(), TOPICS));
        Modal.Builder modal = Modal.create(Interactions.id(KEY, "form", topics.indexOf(topic)), "Open a ticket: " + cut(topic, 25));
        for (int i = 0; i < fields.size(); i++) {
            TicketForm.Field field = fields.get(i);
            modal.addComponents(Label.of(field.label(), TextInput.create("q" + i, field.paragraph() ? TextInputStyle.PARAGRAPH : TextInputStyle.SHORT)
                    .setRequired(field.required()).setMaxLength(field.max()).build()));
        }
        return modal.build();
    }

    /** The form for {@code /ticket open} without a reason, or null where the tickets module is off and no form can be answered. */
    public Modal quickForm(Guild guild) {
        return guild != null && deskOn(guild) ? form(guild, TicketForm.DEFAULT_TOPIC) : null;
    }

    private static String cut(String text, int max) {
        return text.length() > max ? text.substring(0, max) : text;
    }

    // ---- interactions ----

    @Override
    public void button(ButtonInteractionEvent event, String[] args) {
        if (args.length == 0) return;
        switch (args[0]) {
            case "panel" -> panelPressed(event, args);
            case "claim" -> claimPressed(event, args);
            case "close" -> closePressed(event, args);
            case "rate" -> ratePressed(event, args);
            default -> Interactions.reply(event, "This button no longer does anything.");
        }
    }

    private void panelPressed(ButtonInteractionEvent event, String[] args) {
        Guild guild = event.getGuild();
        if (guild == null || event.getMember() == null) return;
        List<String> topics = TicketForm.topics(config.list(guild.getId(), TOPICS));
        int index = args.length > 1 ? parseInt(args[1]) : 0;
        String topic = index >= 0 && index < topics.size() ? topics.get(index) : topics.get(0);
        event.replyModal(form(guild, topic)).queue();
    }

    @Override
    public void modal(ModalInteractionEvent event, String[] args) {
        Guild guild = event.getGuild();
        Member member = event.getMember();
        if (guild == null || member == null || args.length < 2 || !"form".equals(args[0])) return;
        List<String> topics = TicketForm.topics(config.list(guild.getId(), TOPICS));
        int index = parseInt(args[1]);
        // -1 is /ticket open, whose topic is in no panel.
        String topic = index >= 0 && index < topics.size() ? topics.get(index) : TicketForm.DEFAULT_TOPIC;
        List<String> questions = TicketForm.fields(topic, config.list(guild.getId(), FORM)).stream().map(TicketForm.Field::label).toList();
        List<String> answers = new ArrayList<>();
        for (int i = 0; i < questions.size(); i++) {
            var value = event.getValue("q" + i);
            answers.add(value == null ? "" : value.getAsString());
        }
        event.deferReply(true).queue();
        String text = TicketForm.answers(questions, answers);
        openChannel(guild, member, topic, text.length() > 3900 ? text.substring(0, 3900) : text, msg -> event.getHook().sendMessage(msg).queue());
    }

    private void claimPressed(ButtonInteractionEvent event, String[] args) {
        Guild guild = event.getGuild();
        TicketStore.Ticket t = ticket(guild, args);
        if (t == null || !t.open()) {
            Interactions.reply(event, "This ticket is already closed.");
            return;
        }
        if (!Staff.isStaff(event.getMember(), config)) {
            Interactions.reply(event, "Only staff can claim tickets.");
            return;
        }
        if (!store.claim(t.id(), event.getUser().getId())) {
            Interactions.reply(event, "This ticket was already claimed by <@" + store.byId(t.id()).claimedBy() + ">.");
            return;
        }
        audit.record(guild.getId(), event.getUser().getId(), "ticket.claim", "#" + t.id(), "");
        event.reply("🙋 " + event.getUser().getAsMention() + " claimed this ticket and will help you.")
                .setAllowedMentions(EnumSet.noneOf(Message.MentionType.class)).queue();
    }

    private void closePressed(ButtonInteractionEvent event, String[] args) {
        if (!(event.getChannel() instanceof TextChannel channel) || event.getMember() == null) return;
        event.deferReply().queue();
        close(channel, event.getMember(), msg -> event.getHook().sendMessage(msg).queue(ok -> { }, err -> { }));
    }

    private void ratePressed(ButtonInteractionEvent event, String[] args) {
        if (args.length < 3) return;
        long id = parseLong(args[1]);
        int stars = parseInt(args[2]);
        if (!TicketForm.validRating(stars)) return;
        if (!store.rate(id, event.getUser().getId(), stars)) {
            Interactions.reply(event, "You already rated this ticket, or it isn't yours.");
            return;
        }
        TicketStore.Ticket t = store.byId(id);
        if (t != null) audit.record(t.guildId(), event.getUser().getId(), "ticket.rated", "#" + id, stars + " stars");
        event.editMessage("Thanks for rating ticket #" + id + ": " + "⭐".repeat(stars)).setComponents(Collections.emptyList()).queue();
    }

    private TicketStore.Ticket ticket(Guild guild, String[] args) {
        if (guild == null || args.length < 2) return null;
        return store.byId(guild.getId(), parseLong(args[1]));
    }

    // ---- claim, assign, add ----

    /** Staff assign the ticket in {@code channel} to another staff member, who is let into the channel. */
    public String assign(TextChannel channel, Member actor, Member assignee) {
        TicketStore.Ticket t = store.byChannel(channel.getId());
        if (t == null || !t.open()) return "This isn't an open ticket channel.";
        if (!Staff.isStaff(actor, config)) return "Only staff can assign tickets.";
        if (!Staff.isStaff(assignee, config)) return assignee.getEffectiveName() + " isn't staff.";
        store.assign(t.id(), assignee.getId());
        channel.upsertPermissionOverride(assignee).grant(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_HISTORY)
                .queue(ok -> { }, err -> { });
        audit.record(channel.getGuild().getId(), actor.getId(), "ticket.assign", "#" + t.id(), assignee.getId());
        return null;
    }

    /** Lets another member into (or out of) the ticket. */
    public String member(TextChannel channel, Member actor, Member target, boolean add) {
        TicketStore.Ticket t = store.byChannel(channel.getId());
        if (t == null || !t.open()) return "This isn't an open ticket channel.";
        if (!Staff.isStaff(actor, config) && !actor.getId().equals(t.ownerId())) return "Only staff or the ticket opener can do that.";
        if (!add && target.getId().equals(t.ownerId())) return "You can't remove the person who opened the ticket.";
        if (add) {
            channel.upsertPermissionOverride(target).grant(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_HISTORY)
                    .queue(ok -> { }, err -> { });
        } else {
            var override = channel.getPermissionOverride(target);
            if (override != null) override.delete().queue(ok -> { }, err -> { });
        }
        audit.record(channel.getGuild().getId(), actor.getId(), add ? "ticket.add" : "ticket.remove", "#" + t.id(), target.getId());
        return null;
    }

    // ---- closing ----

    /** Closes the ticket in {@code channel}: transcript, rating request, then the channel is deleted. */
    public void close(TextChannel channel, Member requester, Consumer<String> reply) {
        java.util.Optional<String> owner = TicketRules.ownerOf(channel.getTopic());
        TicketStore.Ticket t = store.byChannel(channel.getId());
        if (owner.isEmpty() && t == null) {
            reply.accept("This isn't a ticket channel.");
            return;
        }
        String ownerId = t != null ? t.ownerId() : owner.get();
        boolean isOwner = requester.getId().equals(ownerId);
        if (!TicketRules.canClose(isOwner, Staff.isStaff(requester, config), requester.hasPermission(Permission.ADMINISTRATOR))) {
            reply.accept("Only the ticket opener or staff can close this.");
            return;
        }
        if (t != null && !t.open()) {
            reply.accept("This ticket is already closing.");
            return;
        }
        Guild guild = channel.getGuild();
        if (t == null || !deskOn(guild)) {
            if (t != null) store.close(t.id(), requester.getId(), null, now());
            reply.accept("Closing this ticket in " + TicketRules.CLOSE_DELAY_SECONDS + " seconds...");
            deleteLater(channel, requester);
            return;
        }
        reply.accept("Saving the transcript and closing this ticket in a few seconds...");
        channel.getIterableHistory().takeAsync(TRANSCRIPT_LIMIT).whenComplete((messages, error) -> {
            String transcript = error != null ? "(transcript could not be read: " + error.getMessage() + ")" : transcript(guild, t, messages);
            if (!store.close(t.id(), requester.getId(), transcript, now())) return; // someone else closed it at the same moment
            audit.record(guild.getId(), requester.getId(), "ticket.close", "#" + t.id(), "");
            postTranscript(guild, t, transcript, requester);
            askRating(guild, t);
            deleteLater(channel, requester);
        });
    }

    private void deleteLater(TextChannel channel, Member requester) {
        channel.delete().reason("Ticket closed by " + requester.getUser().getName())
                .queueAfter(TicketRules.CLOSE_DELAY_SECONDS, TimeUnit.SECONDS, ok -> { }, err -> { });
    }

    private String transcript(Guild guild, TicketStore.Ticket t, List<Message> newestFirst) {
        List<Message> messages = new ArrayList<>(newestFirst);
        Collections.reverse(messages);
        Member owner = guild.getMemberById(t.ownerId());
        StringBuilder sb = new StringBuilder(TicketForm.header(t.id(), guild.getName(), owner != null ? owner.getUser().getName() : t.ownerId(),
                t.topic(), t.openedAt()));
        for (Message m : messages) {
            List<String> files = m.getAttachments().stream().map(Message.Attachment::getUrl).toList();
            String content = m.getContentDisplay();
            if (content.isEmpty() && !m.getEmbeds().isEmpty()) content = "[embed] " + (m.getEmbeds().get(0).getDescription() == null ? "" : m.getEmbeds().get(0).getDescription());
            sb.append(TicketForm.line(m.getTimeCreated().toEpochSecond(), m.getAuthor().getName(), content, files)).append('\n');
        }
        return sb.toString();
    }

    private void postTranscript(Guild guild, TicketStore.Ticket t, String transcript, Member closer) {
        TextChannel channel = config.channel(guild, TRANSCRIPT_CHANNEL);
        if (channel == null || !channel.canTalk()) return;
        String rating = config.flag(guild.getId(), RATINGS, true) ? " The opener was asked for a rating." : "";
        channel.sendMessageEmbeds(EmbedUtil.base().setTitle("Ticket #" + t.id() + " closed: " + t.topic())
                        .setDescription("Opened by <@" + t.ownerId() + ">, closed by " + closer.getAsMention() + "."
                                + (t.claimedBy() != null ? " Claimed by <@" + t.claimedBy() + ">." : "") + rating).build())
                .addFiles(FileUpload.fromData(transcript.getBytes(StandardCharsets.UTF_8), "transcript-" + t.id() + ".txt"))
                .setAllowedMentions(EnumSet.noneOf(Message.MentionType.class))
                .queue(ok -> { }, err -> { });
    }

    private void askRating(Guild guild, TicketStore.Ticket t) {
        if (!config.flag(guild.getId(), RATINGS, true)) return;
        Member owner = guild.getMemberById(t.ownerId());
        if (owner == null) return;
        List<Button> stars = new ArrayList<>();
        for (int i = 1; i <= 5; i++) stars.add(Button.secondary(Interactions.id(KEY, "rate", t.id(), i), i + " ⭐"));
        owner.getUser().openPrivateChannel().queue(dm -> dm.sendMessage("Your ticket #" + t.id() + " in **" + guild.getName()
                        + "** was closed. How did we do?").setComponents(ActionRow.of(stars)).queue(ok -> { }, err -> { }),
                err -> { });
    }

    // ---- retention ----

    /** Drops transcripts older than each server's retention setting (0 = keep). Runs on the timer thread. */
    public void applyRetention() {
        long now = now();
        for (String guildId : store.guildsWithTranscripts()) {
            long days = config.number(guildId, RETENTION_DAYS, 30, 0, 3650);
            if (days <= 0) continue;
            store.dropTranscripts(guildId, now - days * 86400);
        }
    }

    static long now() {
        return System.currentTimeMillis() / 1000;
    }

    private static int parseInt(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static long parseLong(String s) {
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
