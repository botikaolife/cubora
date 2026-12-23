package com.mcserver.discordbot.guild.apps;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.guild.DiscordAudit;
import com.mcserver.discordbot.guild.GuildConfig;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.guild.RoleSafety;
import com.mcserver.discordbot.guild.Staff;
import com.mcserver.discordbot.guild.tickets.TicketDesk;
import com.mcserver.discordbot.guild.tickets.TicketForm;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.interactions.callbacks.IModalCallback;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.interactions.components.ActionRow;
import net.dv8tion.jda.api.interactions.components.buttons.Button;
import net.dv8tion.jda.api.interactions.components.text.TextInput;
import net.dv8tion.jda.api.interactions.components.text.TextInputStyle;
import net.dv8tion.jda.api.interactions.modals.Modal;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;

/**
 * Applications (staff, builder, event helper...). Managers define a form with up to five questions, a review channel
 * and an optional role given on acceptance. Members apply with {@code /application apply} or a panel button; staff
 * review in the review channel with Accept, Deny or Interview (which opens a private ticket with the applicant).
 * The applicant gets a direct message for every decision, and each decision is audited.
 */
public class ApplicationCommand implements BotCommand, SlashCapable, Interactions.Handler {

    public static final String MODULE = "applications";
    public static final String KEY = "apply";
    static final String FORMS = "applications.forms";
    static final String REVIEW_CHANNEL = "applications.review-channel-id";

    private final ApplicationStore store;
    private final GuildConfig config;
    private final DiscordAudit audit;
    private final TicketDesk tickets;

    public ApplicationCommand(ApplicationStore store, GuildConfig config, DiscordAudit audit, TicketDesk tickets) {
        this.store = store;
        this.config = config;
        this.audit = audit;
        this.tickets = tickets;
    }

    @Override public String getName() { return "application"; }
    @Override public String getDescription() { return "Apply for a role, and let staff build forms and review applications"; }
    @Override public String getUsage() { return "/application <apply|form|role|reviews|panel|list|view>"; }
    @Override public String getExample() { return "/application apply form:staff"; }
    @Override public String getCategory() { return "Community"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        event.replyPrivate("Please use the slash command: " + getUsage());
    }

    @Override
    public CommandData getSlashData() {
        OptionData form = new OptionData(OptionType.STRING, "form", "Form name, like staff or builder", true).setMaxLength(20);
        OptionData status = new OptionData(OptionType.STRING, "status", "Which applications (default: pending)", false);
        for (ApplicationStore.Status s : ApplicationStore.Status.values()) status.addChoice(s.name().toLowerCase(), s.name());
        return Commands.slash("application", "Apply for a role, and let staff build forms and review applications").addSubcommands(
                new SubcommandData("apply", "Fill in an application form").addOptions(form),
                new SubcommandData("form", "Create or change a form (questions separated by |, up to 5)").addOptions(form,
                        new OptionData(OptionType.STRING, "questions", "Questions separated by | (empty deletes the form)", false)),
                new SubcommandData("role", "Role given when an application for a form is accepted").addOptions(form,
                        new OptionData(OptionType.ROLE, "role", "The role (leave out for none)", false)),
                new SubcommandData("reviews", "Channel where new applications are reviewed").addOptions(
                        new OptionData(OptionType.CHANNEL, "channel", "The staff review channel", true)),
                new SubcommandData("panel", "Post an Apply button for a form").addOptions(form,
                        new OptionData(OptionType.CHANNEL, "channel", "Where to post (default: here)", false)),
                new SubcommandData("list", "List applications").addOptions(status),
                new SubcommandData("view", "Show one application").addOptions(
                        new OptionData(OptionType.INTEGER, "id", "Application number", true).setMinValue(1)));
    }

    private List<String> forms(String guildId) {
        return config.list(guildId, FORMS);
    }

    private List<String> questions(String guildId, String form) {
        return config.list(guildId, "applications.form." + form);
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = event.getGuild();
        Member member = event.getMember();
        if (guild == null || member == null) return;
        String g = guild.getId();
        String sub = event.getSubcommandName() == null ? "list" : event.getSubcommandName();
        String formName = ApplicationStore.formName(event.getOption("form", OptionMapping::getAsString));
        if (sub.equals("apply")) {
            if (formName == null || !forms(g).contains(formName)) {
                Interactions.reply(event, "There is no such form. Open forms: " + (forms(g).isEmpty() ? "none" : String.join(", ", forms(g))));
                return;
            }
            openForm(event, guild, member, formName);
            return;
        }
        boolean manage = List.of("form", "role", "reviews", "panel").contains(sub);
        if (manage ? !Staff.isManager(member) : !Staff.isStaff(member, config)) {
            Interactions.reply(event, manage ? "You need the Manage Server permission to change application forms." : "Only staff can review applications.");
            return;
        }
        switch (sub) {
            case "form" -> {
                if (formName == null) {
                    Interactions.reply(event, "A form name is 1-20 letters, digits or dashes.");
                    return;
                }
                List<String> qs = split(event.getOption("questions", "", OptionMapping::getAsString));
                List<String> all = forms(g);
                if (qs.isEmpty()) {
                    all.remove(formName);
                    config.set(g, "applications.form." + formName, "");
                } else {
                    if (!all.contains(formName)) all.add(formName);
                    config.setList(g, "applications.form." + formName, TicketForm.questions(qs));
                }
                config.setList(g, FORMS, all);
                audit.record(g, member.getId(), "applications.form", formName, String.join(" | ", qs));
                Interactions.reply(event, qs.isEmpty() ? "Deleted the " + formName + " form (past applications are kept)."
                        : "Form " + formName + ": " + String.join(" / ", questions(g, formName)));
            }
            case "role" -> {
                Role role = event.getOption("role", OptionMapping::getAsRole);
                if (formName == null) return;
                if (role != null) {
                    String problem = RoleSafety.setupProblem(member, role);
                    if (problem != null) {
                        Interactions.reply(event, problem);
                        return;
                    }
                }
                config.set(g, "applications.role." + formName, role == null ? "" : role.getId());
                audit.record(g, member.getId(), "applications.role", formName, role == null ? "" : role.getId());
                Interactions.reply(event, role == null ? "No role is given for " + formName + "." : "Accepted " + formName + " applicants get " + role.getAsMention() + ".");
            }
            case "reviews" -> {
                GuildChannel ch = event.getOption("channel", OptionMapping::getAsChannel);
                if (!(ch instanceof TextChannel t) || !t.canTalk()) {
                    Interactions.reply(event, "Please pick a text channel I can post in.");
                    return;
                }
                config.set(g, REVIEW_CHANNEL, t.getId());
                audit.record(g, member.getId(), "applications.reviews", t.getId(), "");
                Interactions.reply(event, "New applications will be posted in " + t.getAsMention() + ".");
            }
            case "panel" -> {
                if (formName == null || !forms(g).contains(formName)) {
                    Interactions.reply(event, "Create the form first with /application form.");
                    return;
                }
                GuildChannel picked = event.getOption("channel", OptionMapping::getAsChannel);
                TextChannel channel = picked instanceof TextChannel t ? t : event.getChannel() instanceof TextChannel t2 ? t2 : null;
                if (channel == null || !channel.canTalk()) {
                    Interactions.reply(event, "I can't post in that channel.");
                    return;
                }
                channel.sendMessageEmbeds(EmbedUtil.base().setTitle("Apply: " + formName)
                                .setDescription("Press the button to fill in the " + formName + " application.").build())
                        .setActionRow(Button.primary(Interactions.id(KEY, "open", formName), "Apply"))
                        .queue(ok -> Interactions.reply(event, "Posted in " + channel.getAsMention() + "."),
                                err -> Interactions.reply(event, "Couldn't post: " + err.getMessage()));
            }
            case "view" -> {
                ApplicationStore.Application a = store.find(g, event.getOption("id", 0L, OptionMapping::getAsLong));
                if (a == null) {
                    Interactions.reply(event, "There is no such application here.");
                    return;
                }
                event.replyEmbeds(card(a).build()).setEphemeral(true).queue();
            }
            default -> {
                ApplicationStore.Status st = ApplicationStore.Status.valueOf(event.getOption("status", "PENDING", OptionMapping::getAsString));
                StringBuilder sb = new StringBuilder();
                for (ApplicationStore.Application a : store.withStatus(g, st, 20)) {
                    sb.append("#").append(a.id()).append(" ").append(a.form()).append(" by <@").append(a.userId()).append("> <t:")
                            .append(a.createdAt()).append(":R>\n");
                }
                Interactions.reply(event, sb.isEmpty() ? "No " + st.name().toLowerCase() + " applications." : sb.toString());
            }
        }
    }

    private <T extends net.dv8tion.jda.api.interactions.callbacks.IReplyCallback & IModalCallback> void openForm(T event, Guild guild, Member member, String form) {
        if (store.hasOpen(guild.getId(), member.getId(), form)) {
            Interactions.reply(event, "You already have a " + form + " application waiting for a decision.");
            return;
        }
        if (config.id(guild.getId(), REVIEW_CHANNEL).isEmpty()) {
            Interactions.reply(event, "Applications aren't being reviewed yet. Please ask the staff.");
            return;
        }
        List<String> qs = TicketForm.questions(questions(guild.getId(), form));
        Modal.Builder modal = Modal.create(Interactions.id(KEY, "submit", form), "Application: " + form);
        for (int i = 0; i < qs.size(); i++) {
            modal.addComponents(ActionRow.of(TextInput.create("q" + i, qs.get(i), TextInputStyle.PARAGRAPH)
                    .setRequired(true).setMaxLength(1000).build()));
        }
        event.replyModal(modal.build()).queue();
    }

    private EmbedBuilder card(ApplicationStore.Application a) {
        String answers = a.answers().length() > 3800 ? a.answers().substring(0, 3800) + "..." : a.answers();
        EmbedBuilder e = EmbedUtil.base().setTitle("Application #" + a.id() + ": " + a.form())
                .setDescription("From <@" + a.userId() + "> (" + a.userId() + ")\n\n" + answers)
                .addField("Status", a.status().name().toLowerCase(), true);
        if (a.reviewerId() != null) e.addField("Reviewer", "<@" + a.reviewerId() + ">", true);
        if (a.reason() != null && !a.reason().isEmpty()) e.addField("Reason", a.reason(), false);
        return e;
    }

    private static List<Button> reviewButtons(long id) {
        return List.of(Button.success(Interactions.id(KEY, "decide", id, "ACCEPTED"), "Accept"),
                Button.danger(Interactions.id(KEY, "decide", id, "DENIED"), "Deny"),
                Button.secondary(Interactions.id(KEY, "decide", id, "INTERVIEW"), "Interview"));
    }

    @Override
    public void button(ButtonInteractionEvent event, String[] args) {
        Guild guild = event.getGuild();
        Member member = event.getMember();
        if (guild == null || member == null || args.length < 2) return;
        if (args[0].equals("open")) {
            String form = ApplicationStore.formName(args[1]);
            if (form == null || !forms(guild.getId()).contains(form)) {
                Interactions.reply(event, "This form was removed.");
                return;
            }
            openForm(event, guild, member, form);
            return;
        }
        if (!args[0].equals("decide") || args.length < 3) return;
        if (!Staff.isStaff(member, config)) {
            Interactions.reply(event, "Only staff can review applications.");
            return;
        }
        ApplicationStore.Application a = store.find(guild.getId(), parse(args[1]));
        ApplicationStore.Status to;
        try {
            to = ApplicationStore.Status.valueOf(args[2]);
        } catch (IllegalArgumentException e) {
            return;
        }
        if (a == null || !ApplicationStore.canMove(a.status(), to)) {
            Interactions.reply(event, "This application was already decided.");
            return;
        }
        if (to == ApplicationStore.Status.INTERVIEW) {
            decide(event, guild, member, a, to, "");
            return;
        }
        event.replyModal(Modal.create(Interactions.id(KEY, "reason", a.id(), to.name()), (to == ApplicationStore.Status.ACCEPTED ? "Accept" : "Deny") + " #" + a.id())
                .addComponents(ActionRow.of(TextInput.create("reason", "Reason (sent to the applicant)", TextInputStyle.PARAGRAPH)
                        .setRequired(false).setMaxLength(500).build())).build()).queue();
    }

    @Override
    public void modal(ModalInteractionEvent event, String[] args) {
        Guild guild = event.getGuild();
        Member member = event.getMember();
        if (guild == null || member == null || args.length < 2) return;
        if (args[0].equals("submit")) {
            String form = ApplicationStore.formName(args[1]);
            if (form == null || !forms(guild.getId()).contains(form)) {
                Interactions.reply(event, "This form was removed while you were filling it in.");
                return;
            }
            if (store.hasOpen(guild.getId(), member.getId(), form)) {
                Interactions.reply(event, "You already have a " + form + " application waiting for a decision.");
                return;
            }
            List<String> qs = TicketForm.questions(questions(guild.getId(), form));
            List<String> answers = new ArrayList<>();
            for (int i = 0; i < qs.size(); i++) {
                var v = event.getValue("q" + i);
                answers.add(v == null ? "" : v.getAsString());
            }
            long id = store.create(guild.getId(), member.getId(), form, TicketForm.answers(qs, answers));
            ApplicationStore.Application a = store.find(guild.getId(), id);
            TextChannel review = guild.getTextChannelById(config.id(guild.getId(), REVIEW_CHANNEL));
            if (review != null && review.canTalk()) {
                review.sendMessageEmbeds(card(a).build()).setActionRow(reviewButtons(id))
                        .setAllowedMentions(EnumSet.noneOf(Message.MentionType.class)).queue(ok -> { }, err -> { });
            }
            Interactions.reply(event, "Your application #" + id + " was sent. You'll get a direct message when it is decided.");
            return;
        }
        if (!args[0].equals("reason") || args.length < 3) return;
        if (!Staff.isStaff(member, config)) {
            Interactions.reply(event, "Only staff can review applications.");
            return;
        }
        ApplicationStore.Application a = store.find(guild.getId(), parse(args[1]));
        ApplicationStore.Status to;
        try {
            to = ApplicationStore.Status.valueOf(args[2]);
        } catch (IllegalArgumentException e) {
            return;
        }
        if (a == null || !ApplicationStore.canMove(a.status(), to)) {
            Interactions.reply(event, "This application was already decided.");
            return;
        }
        var reason = event.getValue("reason");
        decide(event, guild, member, a, to, reason == null ? "" : reason.getAsString().trim());
    }

    private void decide(net.dv8tion.jda.api.interactions.callbacks.IReplyCallback event, Guild guild, Member reviewer,
                        ApplicationStore.Application a, ApplicationStore.Status to, String reason) {
        if (!store.decide(a.id(), a.status(), to, reviewer.getId(), reason)) {
            Interactions.reply(event, "Someone else decided this application first.");
            return;
        }
        audit.record(guild.getId(), reviewer.getId(), "application." + to.name().toLowerCase(), "#" + a.id(), reason);
        ApplicationStore.Application now = store.find(guild.getId(), a.id());
        // Update the review message when this was pressed there.
        if (event instanceof ButtonInteractionEvent b) {
            b.getMessage().editMessageEmbeds(card(now).build())
                    .setComponents(to == ApplicationStore.Status.INTERVIEW ? List.of(ActionRow.of(reviewButtons(a.id()).subList(0, 2))) : Collections.emptyList())
                    .queue(ok -> { }, err -> { });
        } else if (event instanceof ModalInteractionEvent m && m.getMessage() != null) {
            m.getMessage().editMessageEmbeds(card(now).build()).setComponents(Collections.emptyList()).queue(ok -> { }, err -> { });
        }
        Member applicant = guild.getMemberById(a.userId());
        String note = "";
        if (to == ApplicationStore.Status.ACCEPTED && applicant != null) {
            Role role = guild.getRoleById(config.id(guild.getId(), "applications.role." + a.form()));
            if (role != null) {
                String problem = RoleSafety.problem(role);
                if (problem == null) guild.addRoleToMember(applicant, role).reason("Application #" + a.id() + " accepted").queue(ok -> { }, err -> { });
                else note = " The role was not given: " + problem;
            }
        }
        if (to == ApplicationStore.Status.INTERVIEW && applicant != null) {
            tickets.open(guild, applicant, "Interview: " + a.form() + " #" + a.id(),
                    "Interview for application #" + a.id() + ", started by " + reviewer.getEffectiveName(), msg -> { });
        }
        if (applicant != null) {
            String text = switch (to) {
                case ACCEPTED -> "🎉 Your " + a.form() + " application in **" + guild.getName() + "** was accepted!";
                case DENIED -> "Your " + a.form() + " application in **" + guild.getName() + "** was not accepted this time.";
                default -> "The staff of **" + guild.getName() + "** would like to talk about your " + a.form()
                        + " application. A private ticket was opened for you there.";
            };
            String dm = text + (reason.isEmpty() ? "" : "\nReason: " + reason);
            applicant.getUser().openPrivateChannel().queue(ch -> ch.sendMessage(dm).queue(ok -> { }, err -> { }), err -> { });
        }
        Interactions.reply(event, "Application #" + a.id() + " is now " + to.name().toLowerCase() + "." + note);
    }

    private static long parse(String s) {
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static List<String> split(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        return Arrays.stream(raw.split("\\|")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }
}
