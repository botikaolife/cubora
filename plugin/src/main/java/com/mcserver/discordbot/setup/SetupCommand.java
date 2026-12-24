package com.mcserver.discordbot.setup;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.commands.ReplyPolicy;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.EntitySelectInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.callbacks.IMessageEditCallback;
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.modals.Modal;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * {@code /setup}: asks who the Discord server is for, how many people, what they use and how it should look, shows the
 * result, and builds it. On a server that was set up before it opens on the preview, and every answer can be changed.
 *
 * Everyone in the channel sees the screen, but only the owner, Administrators and {@code server-admin.owner-user-ids}
 * can use it; that is checked on every press. Nothing is made before "Build it", and only what was in the list of old
 * things is deleted, after its own button.
 * Register this one object as a command AND as a JDA listener.
 */
public class SetupCommand extends ListenerAdapter implements BotCommand, SlashCapable {

    private static final String DESCRIPTION = "Build this Discord server, or change how it looks";

    private final SetupRunner runner;
    private final SetupScreens screens;
    private final Set<String> ownerIds;
    private final Map<String, SetupSession> sessions = new ConcurrentHashMap<>();

    public SetupCommand(SetupRunner runner, Set<String> ownerIds) {
        this.runner = runner;
        this.screens = new SetupScreens(runner.library());
        this.ownerIds = ownerIds;
    }

    public SetupRunner runner() {
        return runner;
    }

    @Override public String getName() { return "setup"; }
    @Override public String getDescription() { return DESCRIPTION; }
    @Override public String getUsage() { return "/setup"; }
    @Override public String getExample() { return "/setup"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        event.replyPrivate("`/setup` uses menus and buttons, so it only works as a slash command. Type `/setup` instead.");
    }

    @Override
    public CommandData getSlashData() {
        return Commands.slash("setup", DESCRIPTION);
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        open(event, event.getGuild(), event.getMember());
    }

    private void open(IReplyCallback event, Guild guild, Member member) {
        if (guild == null || member == null) {
            refuse(event, ReplyPolicy.Surface.ERROR, "Run this inside a server.");
            return;
        }
        if (!allowed(member)) {
            refuse(event, ReplyPolicy.Surface.ERROR, "Only the server owner or an Administrator can set up this server.");
            return;
        }
        sessions.values().removeIf(SetupSession::expired);
        String id = newId();
        SetupSession session = new SetupSession(id, guild.getId(), runner.service().choices(guild.getId()));
        SetupScreens.Screen screen = screen(guild, session);
        sessions.put(id, session);
        event.replyEmbeds(screen.embed()).setComponents(screen.rows())
                .setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.SETUP_WIZARD)).queue();
    }

    // --- interactions ------------------------------------------------------------------------------

    @Override
    public void onButtonInteraction(ButtonInteractionEvent event) {
        String id = event.getComponentId();
        if (!id.startsWith(SetupScreens.PREFIX)) return;
        if (id.equals(SetupScreens.OPEN)) {
            open(event, event.getGuild(), event.getMember());
            return;
        }
        if (id.equals(SetupScreens.YES) || id.equals(SetupScreens.NO)) {
            answered(event, id.equals(SetupScreens.YES));
            return;
        }
        SetupSession session = session(event, id, event.getGuild(), event.getMember());
        if (session == null) return;
        synchronized (session) {
            press(event, session, action(id));
        }
    }

    /** The answer to the question the bot asks when it joins a Discord server. */
    private void answered(ButtonInteractionEvent event, boolean yes) {
        Guild guild = event.getGuild();
        if (guild == null || event.getMember() == null || !allowed(event.getMember())) {
            refuse(event, ReplyPolicy.Surface.BUTTON_REJECTION, "Only the server owner or an Administrator can decide that.");
            return;
        }
        if (!yes) {
            event.editMessageEmbeds(EmbedUtil.base().setTimestamp(null).setTitle("OK, I leave everything as it is")
                    .setDescription("Type `/setup` whenever you want me to build it.").build()).setComponents(List.of()).queue();
            return;
        }
        SetupSession session = new SetupSession(newId(), guild.getId(), runner.service().choices(guild.getId()));
        session.step = SetupSession.Step.REVIEW;
        sessions.put(session.id, session);
        synchronized (session) {
            // A new empty server is built at once. Where there is something already, the plan is shown first.
            if (runner.draft(guild, session.order()).untouched()) build(event, session);
            else show(event, guild, session);
        }
    }

    private static String newId() {
        return Long.toString(ThreadLocalRandom.current().nextLong(Long.MAX_VALUE), 36);
    }

    private void press(ButtonInteractionEvent event, SetupSession s, String action) {
        SetupChoices c = s.choices;
        CustomThemeEditor editor = s.editor;
        switch (action) {
            case "who.friends" -> s.answered(c.withAudience(Blueprint.Audience.FRIENDS), SetupSession.Step.SIZE);
            case "who.community" -> s.answered(c.withAudience(Blueprint.Audience.COMMUNITY), SetupSession.Step.SIZE);
            case "who.fans" -> s.answered(c.withAudience(Blueprint.Audience.FANS), SetupSession.Step.SIZE);
            case "size.small" -> s.answered(c.withSize(Blueprint.Size.SMALL), SetupSession.Step.USES);
            case "size.medium" -> s.answered(c.withSize(Blueprint.Size.MEDIUM), SetupSession.Step.USES);
            case "size.large" -> s.answered(c.withSize(Blueprint.Size.LARGE), SetupSession.Step.USES);
            case "uses-done" -> s.answered(c, SetupSession.Step.LOOK);
            case "back.who", "go.who" -> s.step = SetupSession.Step.WHO;
            case "back.size", "go.size" -> s.step = SetupSession.Step.SIZE;
            case "back.uses", "go.uses" -> s.step = SetupSession.Step.USES;
            case "go.look" -> s.step = SetupSession.Step.LOOK;
            case "go.review" -> s.step = SetupSession.Step.REVIEW;
            case "restyle" -> s.restyleFound = !s.restyleFound;
            case "go.customize" -> {
                Theme base = runner.library().base(c);
                if (base != null) {
                    s.editor = new CustomThemeEditor(base, c.editsFor(base));
                    s.section = CustomThemeEditor.ROLES;
                    s.selected = null;
                    s.step = SetupSession.Step.CUSTOMIZE;
                }
            }
            case "toggle" -> {
                if (editor != null && s.selected != null) editor.toggleRemoved(s.selected);
            }
            case "undo" -> {
                if (editor != null) editor.reset();
            }
            case "rename" -> {
                if (editor == null || s.selected == null) break;
                TextInput name = TextInput.create("name", TextInputStyle.SHORT).setRequiredRange(1, 100)
                        .setValue(editor.item(s.selected).name()).build();
                event.replyModal(Modal.create(SetupScreens.id(s, "rename"), "Rename").addComponents(Label.of("New name", name)).build()).queue();
                return;
            }
            case "customize-done" -> {
                if (editor == null || editor.preview().problem() != null) break;
                s.choices = c.withEdits(editor.base(), editor.toCustomTheme());
                s.step = SetupSession.Step.REVIEW;
            }
            case "cancel" -> {
                sessions.remove(s.id);
                event.editMessageEmbeds(EmbedUtil.base().setTitle("Setup closed").setDescription("Nothing was changed.").build())
                        .setComponents(List.of()).queue();
                return;
            }
            case "address" -> {
                TextInput address = TextInput.create("address", TextInputStyle.SHORT).setRequired(false).setMaxLength(100)
                        .setPlaceholder("play.example.com").setValue(blankToNull(runner.service().address(s.guildId))).build();
                event.replyModal(Modal.create(SetupScreens.id(s, "address"), "How people join your Minecraft server")
                        .addComponents(Label.of("Server address", address)).build()).queue();
                return;
            }
            case "build" -> {
                List<OldThings.Old> old = old(event.getGuild(), s);
                if (old.isEmpty()) {
                    build(event, s);
                    return;
                }
                s.step = SetupSession.Step.OLD;
            }
            case "old.roles" -> {
                s.oldRoles = !s.oldRoles;
                old(event.getGuild(), s);
            }
            case "old.keep" -> {
                s.delete = Set.of();
                build(event, s);
                return;
            }
            case "old.delete" -> {
                s.delete = s.listed.stream().map(OldThings.Old::id).collect(Collectors.toSet());
                build(event, s);
                return;
            }
            default -> { }
        }
        show(event, event.getGuild(), s);
    }

    @Override
    public void onStringSelectInteraction(StringSelectInteractionEvent event) {
        String id = event.getComponentId();
        if (!id.startsWith(SetupScreens.PREFIX)) return;
        SetupSession s = session(event, id, event.getGuild(), event.getMember());
        if (s == null) return;
        synchronized (s) {
            switch (action(id)) {
                case "uses" -> s.choices = s.choices.withUses(event.getValues());
                case "look" -> s.answered(s.choices.withLook(event.getValues().get(0)), SetupSession.Step.REVIEW);
                case "section" -> {
                    s.section = event.getValues().get(0);
                    s.selected = null;
                }
                case "item" -> s.selected = event.getValues().get(0);
                default -> { }
            }
            show(event, event.getGuild(), s);
        }
    }

    @Override
    public void onEntitySelectInteraction(EntitySelectInteractionEvent event) {
        String id = event.getComponentId();
        if (!id.startsWith(SetupScreens.PREFIX)) return;
        SetupSession s = session(event, id, event.getGuild(), event.getMember());
        if (s == null) return;
        synchronized (s) {
            if (!event.getValues().isEmpty()) s.chatId = event.getValues().get(0).getId();
            show(event, event.getGuild(), s);
        }
    }

    @Override
    public void onModalInteraction(ModalInteractionEvent event) {
        String id = event.getModalId();
        if (!id.startsWith(SetupScreens.PREFIX)) return;
        SetupSession s = session(event, id, event.getGuild(), event.getMember());
        if (s == null) return;
        synchronized (s) {
            if (action(id).equals("address")) {
                var typed = event.getValue("address");
                String problem = runner.address(event.getGuild(), typed == null ? "" : typed.getAsString(), event.getUser().getId());
                if (problem != null) {
                    refuse(event, ReplyPolicy.Surface.ERROR, problem);
                    return;
                }
                show(event, event.getGuild(), s);
                return;
            }
            var input = event.getValue("name");
            if (s.editor != null && s.selected != null) {
                try {
                    s.editor.rename(s.selected, input == null ? null : input.getAsString());
                } catch (IllegalArgumentException e) {
                    refuse(event, ReplyPolicy.Surface.ERROR, "That name can't be used: " + e.getMessage() + ".");
                    return;
                }
            }
            show(event, event.getGuild(), s);
        }
    }

    /** Lists the old things for the screen. Roles count only when the admin asked for them. @return every old channel, or role too */
    private List<OldThings.Old> old(Guild guild, SetupSession s) {
        List<OldThings.Old> all;
        try {
            all = runner.draft(guild, s.order()).old().stream().filter(one -> s.oldRoles || !one.role()).toList();
        } catch (IllegalArgumentException e) {
            all = List.of(); // the build says what is wrong
        }
        s.listed = OldThings.fitting(all, 3500);
        s.oldTotal = all.size();
        return all;
    }

    private static String blankToNull(String text) {
        return text.isBlank() ? null : text;
    }

    // --- building ----------------------------------------------------------------------------------

    private void build(ButtonInteractionEvent event, SetupSession s) {
        Guild guild = event.getGuild();
        SetupRunner.Draft draft;
        try {
            draft = runner.draft(guild, s.order());
        } catch (IllegalArgumentException e) {
            refuse(event, ReplyPolicy.Surface.ERROR, "I can't build this: " + e.getMessage());
            return;
        }
        // The server may have changed since the preview was drawn.
        if (!draft.ready()) {
            s.step = SetupSession.Step.REVIEW;
            show(event, guild, s);
            return;
        }
        String mention = event.getUser().getAsMention();
        // The first answer to the press goes out before the worker may edit it.
        event.deferEdit().queue();
        boolean started = runner.start(guild, s.order(), event.getUser().getId(),
                embed -> event.getHook().editOriginalEmbeds(embed).queue(ok -> { }, err -> { }),
                (summary, result) -> deliver(event, summary, mention, result, s.delete));
        if (!started) {
            event.getHook().sendMessage("This server is being built right now. Wait for it to finish, then run `/setup` again.")
                    .setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.ERROR)).queue();
            return;
        }
        sessions.remove(s.id);
        event.getHook().editOriginalEmbeds(SetupRunner.building(draft.plan().theme().name(),
                "This takes a minute, because Discord limits how fast channels can be made.")).setComponents(List.of()).queue(ok -> { }, err -> { });
    }

    /**
     * Shows the summary: in the setup message, else as a follow-up, else in a direct message. Only when all three fail
     * does a short notice with the counts go into the channel, so nobody waits for a build that already ended.
     */
    private static void deliver(ButtonInteractionEvent event, MessageEmbed summary, String mention, ServerBuilder.Result result, Set<String> deleted) {
        // The setup message went with its channel: the summary goes to the new staff channel, which only staff can read.
        String staff = result == null || !deleted.contains(event.getChannel().getId()) ? null
                : result.ids().getOrDefault("staff-chat", result.ids().get("logs"));
        TextChannel place = staff == null ? null : event.getGuild().getTextChannelById(staff);
        if (place != null && place.canTalk()) {
            place.sendMessage(mention).addEmbeds(summary).queue(ok -> { }, err -> { });
            return;
        }
        event.getHook().editOriginalEmbeds(summary).setComponents(List.of()).queue(ok -> { }, editError ->
                event.getHook().sendMessageEmbeds(summary).queue(ok -> { }, followUpError ->
                        event.getUser().openPrivateChannel().queue(
                                dm -> dm.sendMessageEmbeds(summary).queue(ok -> { }, dmError -> notifyChannel(event, mention, result)),
                                dmError -> notifyChannel(event, mention, result))));
    }

    private static void notifyChannel(ButtonInteractionEvent event, String mention, ServerBuilder.Result result) {
        event.getChannel().sendMessage(SummaryView.fallbackNotice(mention, result == null ? 0 : result.created().size(),
                result == null ? 0 : result.failed().size(), result == null ? 0 : result.skipped().size())).queue(ok -> { }, err -> { });
    }

    // --- helpers -----------------------------------------------------------------------------------

    private void show(IMessageEditCallback event, Guild guild, SetupSession session) {
        SetupScreens.Screen screen = screen(guild, session);
        event.editMessageEmbeds(screen.embed()).setComponents(screen.rows()).queue();
    }

    /** The screen of the current step. A preview that cannot be made leads to the theme question instead. */
    private SetupScreens.Screen screen(Guild guild, SetupSession session) {
        if (session.step != SetupSession.Step.REVIEW) return screens.draw(session, null);
        SetupRunner.Draft draft;
        try {
            draft = runner.draft(guild, session.order());
        } catch (IllegalArgumentException e) {
            // The theme file is gone, or old renames clash with this theme: start this part over.
            session.choices = new SetupChoices(session.choices.audience(), session.choices.size(), session.choices.uses(),
                    SetupChoices.DEFAULT_LOOK, Set.of(), Map.of());
            session.step = SetupSession.Step.LOOK;
            return screens.draw(session, null);
        }
        session.reviewed = true;
        return screens.draw(session, draft);
    }

    /** The open session of this component, or null after telling the person why not. Rights are checked on every press. */
    private SetupSession session(IReplyCallback event, String componentId, Guild guild, Member member) {
        if (guild == null || member == null || !allowed(member)) {
            refuse(event, ReplyPolicy.Surface.BUTTON_REJECTION, "You can look, but only an Administrator can change the setup.");
            return null;
        }
        String[] parts = componentId.split(":", 3);
        SetupSession session = parts.length < 3 ? null : sessions.get(parts[1]);
        if (session == null || !session.guildId.equals(guild.getId()) || session.expired()) {
            refuse(event, ReplyPolicy.Surface.BUTTON_REJECTION, "This setup was closed. Run `/setup` again.");
            return null;
        }
        session.touch();
        return session;
    }

    private static String action(String componentId) {
        return componentId.split(":", 3)[2];
    }

    private static void refuse(IReplyCallback event, ReplyPolicy.Surface surface, String text) {
        event.reply(text).setEphemeral(ReplyPolicy.isPrivate(surface)).queue();
    }

    private boolean allowed(Member member) {
        return member.isOwner() || member.hasPermission(Permission.ADMINISTRATOR) || ownerIds.contains(member.getId());
    }
}
