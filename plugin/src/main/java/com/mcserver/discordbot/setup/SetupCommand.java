package com.mcserver.discordbot.setup;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.ReplyPolicy;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.commands.SlashText;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.callbacks.IMessageEditCallback;
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.components.ActionRow;
import net.dv8tion.jda.api.interactions.components.buttons.Button;
import net.dv8tion.jda.api.interactions.components.selections.SelectOption;
import net.dv8tion.jda.api.interactions.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.interactions.components.text.TextInput;
import net.dv8tion.jda.api.interactions.components.text.TextInputStyle;
import net.dv8tion.jda.api.interactions.modals.Modal;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * {@code /setup} - the guided server builder.
 *
 * <ol>
 *   <li>pick a theme from a menu;</li>
 *   <li>see a preview of what would be created (new vs. already there), tick or untick optional parts
 *       (voice channels, Minecraft bridge, tickets, suggestions) and see whether the bot has the permissions it needs;</li>
 *   <li>press <b>Build it</b>; a summary lists what was created, reused, configured and what failed.</li>
 * </ol>
 *
 * Only the server owner, Administrators and {@code server-admin.owner-user-ids} may use it. Everything is
 * ephemeral (only the person running it sees it) and additive: nothing is deleted or renamed.
 * Register this one object as a command AND as a JDA listener.
 */
public class SetupCommand extends ListenerAdapter implements BotCommand, SlashCapable {

    private static final String P = "mcsetup";
    private static final long SESSION_SECONDS = 900;

    private static final class Session {
        String guildId;
        String themeId;
        Set<String> features = new LinkedHashSet<>(Theme.FEATURES);
        Instant expires = Instant.now().plusSeconds(SESSION_SECONDS);
        /** The custom layout being edited, or null when the wizard is not on the edit screen. */
        CustomThemeEditor editor;
        int page;
        String selectedKey;
        /** One line shown once on the next edit screen (for example "Saved layout forgotten"). */
        String flash;
    }

    private static final String EDIT = P + ":edit:";

    private final Supplier<List<Theme>> themes;
    private final SetupService service;
    private final Set<String> ownerIds;
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    /** One build per server at a time. */
    private final GuildBuildGuard guard = new GuildBuildGuard();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Minecord-Setup");
        t.setDaemon(true);
        return t;
    });

    public SetupCommand(Supplier<List<Theme>> themes, SetupService service, Set<String> ownerIds) {
        this.themes = themes;
        this.service = service;
        this.ownerIds = ownerIds;
    }

    @Override public String getName() { return "setup"; }
    @Override public String getDescription() { return "Build your Discord server from a theme and configure Minecord"; }
    @Override public String getUsage() { return "/setup"; }
    @Override public String getExample() { return "/setup"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        event.replyPrivate("`/setup` uses menus and buttons, so it only works as a slash command. Type `/setup` instead.");
    }

    @Override
    public CommandData getSlashData() {
        return Commands.slash("setup", "Build your Discord server from a theme and configure Minecord");
    }

    // --- entry point -------------------------------------------------------------------------------

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = event.getGuild();
        Member member = event.getMember();
        if (guild == null || member == null) {
            event.reply("Run this inside a server.").setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.ERROR)).queue();
            return;
        }
        if (!allowed(member)) {
            event.reply("Only the server owner or an Administrator can run the setup wizard.").setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.ERROR)).queue();
            return;
        }
        Session started = new Session();
        started.guildId = guild.getId();
        sessions.put(key(guild, member), started);
        event.replyEmbeds(home(guild)).setComponents(List.of(ActionRow.of(themeMenu(guild))))
                .setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.SETUP_WIZARD)).queue();
    }

    // --- interactions ------------------------------------------------------------------------------

    @Override
    public void onStringSelectInteraction(StringSelectInteractionEvent event) {
        String id = event.getComponentId();
        if (!id.startsWith(P + ":")) return;
        Guild guild = event.getGuild();
        Member member = event.getMember();
        Session session = checked(event.getUser().getId(), guild, member);
        if (session == null) {
            event.reply("This setup session expired or isn't yours. Run `/setup` again.").setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.BUTTON_REJECTION)).queue();
            return;
        }
        if (id.equals(EDIT + "item")) {
            if (session.editor == null) {
                event.reply("This customize screen is closed. Pick a theme and press Customize again.").setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.BUTTON_REJECTION)).queue();
                return;
            }
            touch(session);
            session.selectedKey = event.getValues().get(0);
            showEdit(event, session);
            return;
        }
        if (id.equals(P + ":theme")) {
            session.themeId = event.getValues().get(0);
            session.editor = null;
            Theme chosen = service.resolveTheme(guild.getId(), session.themeId, themes.get()).theme();
            session.features = chosen == null ? new LinkedHashSet<>() : new LinkedHashSet<>(featuresOf(chosen));
        } else if (id.equals(P + ":features") && session.themeId != null) {
            session.features = new LinkedHashSet<>(event.getValues());
        }
        showPreview(event, guild, session);
    }

    @Override
    public void onButtonInteraction(ButtonInteractionEvent event) {
        String id = event.getComponentId();
        if (!id.startsWith(P + ":")) return;
        Guild guild = event.getGuild();
        Member member = event.getMember();
        Session session = checked(event.getUser().getId(), guild, member);
        if (session == null) {
            event.reply("This setup session expired or isn't yours. Run `/setup` again.").setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.BUTTON_REJECTION)).queue();
            return;
        }
        switch (id) {
            case P + ":cancel" -> {
                sessions.remove(key(guild, member));
                event.editMessageEmbeds(EmbedUtil.base().setTitle("Setup cancelled").setDescription("Nothing was changed.").build())
                        .setComponents(List.of()).queue();
            }
            case P + ":back" -> {
                session.themeId = null;
                session.editor = null;
                event.editMessageEmbeds(home(guild)).setComponents(List.of(ActionRow.of(themeMenu(guild)))).queue();
            }
            case P + ":build" -> build(event, guild, member, session);
            case P + ":customize" -> {
                String problem = openEditor(guild, session);
                if (problem != null) {
                    event.reply(problem).setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.ERROR)).queue();
                } else {
                    showEdit(event, session);
                }
            }
            default -> {
                if (id.startsWith(EDIT)) editButton(event, guild, session, id.substring(EDIT.length()));
            }
        }
    }

    private void build(ButtonInteractionEvent event, Guild guild, Member member, Session session) {
        ThemeResolver resolved = service.resolveTheme(guild.getId(), session.themeId, themes.get());
        Theme theme = resolved.theme();
        List<String> missing = ServerBuilder.missingPermissions(guild);
        if (theme == null || !missing.isEmpty()) {
            event.reply(theme == null ? resolved.problem() : "I can't build yet" + (missing.isEmpty() ? "." : ": I'm missing " + String.join(", ", missing) + ".")).setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.ERROR)).queue();
            return;
        }
        Set<String> features = Set.copyOf(session.features);
        // The server may have changed since the preview was drawn, so the check is made again here.
        SetupPreflight.Result check = SetupPreflight.check(SetupPlanner.plan(theme, features, ServerBuilder.existingOf(guild)), facts(guild));
        if (!check.ok()) {
            event.reply("I can't build yet:\n" + PreflightView.bullets("❌", check.blockers(), 1500)).setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.ERROR)).queue();
            return;
        }
        String guildId = guild.getId();
        String mention = member.getAsMention();
        if (!guard.tryStart(guildId)) {
            event.reply("A setup build is already running on this server. Wait for its summary, then run `/setup` again if something is missing.")
                    .setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.ERROR)).queue();
            return;
        }
        sessions.remove(key(guild, member));
        event.editMessageEmbeds(buildingEmbed(theme, "This takes a little while because Discord limits how fast channels can be made. I'll update this message when it's done."))
                .setComponents(List.of()).queue();

        try {
            worker.execute(() -> {
                MessageEmbed summary;
                ServerBuilder.Result built = null;
                try {
                    SetupPlanner.Plan plan = SetupPlanner.plan(theme, features, ServerBuilder.existingOf(guild));
                    int total = plan.items().size();
                    ServerBuilder.Result result = ServerBuilder.build(guild, plan, BuildControl.standard(), report ->
                            event.getHook().editOriginalEmbeds(buildingEmbed(theme, BuildControl.progressLine(report.handled(), total)))
                                    .queue(ok -> { }, err -> { }));
                    built = result;
                    List<String> configured = service.configure(guild, plan, result);
                    summary = summary(theme, result, configured);
                } catch (RuntimeException e) {
                    summary = EmbedUtil.base().setTitle("❌ Setup stopped").setDescription(SummaryView.stopped(e.getMessage())).build();
                } finally {
                    guard.finish(guildId);
                }
                deliver(event, summary, mention, built);
            });
        } catch (RuntimeException e) {
            guard.finish(guildId);
            throw e;
        }
    }

    private static MessageEmbed buildingEmbed(Theme theme, String line) {
        return EmbedUtil.base().setTitle("⏳ Building " + theme.name() + "...").setDescription(line).build();
    }

    /** What the guild looks like now, for {@link SetupPreflight}. */
    private static SetupPreflight.Facts facts(Guild guild) {
        return new SetupPreflight.Facts(guild.getRoles().size(), guild.getChannels().size(),
                name -> guild.getCategoriesByName(name, true).stream().findFirst().map(c -> c.getChannels().size()).orElse(0),
                guild.getSelfMember().getPermissions().stream().map(Permission::name).collect(Collectors.toSet()));
    }

    // --- custom layout editor ----------------------------------------------------------------------

    @Override
    public void onModalInteraction(ModalInteractionEvent event) {
        if (!event.getModalId().equals(EDIT + "rename")) return;
        Guild guild = event.getGuild();
        Member member = event.getMember();
        Session session = checked(event.getUser().getId(), guild, member);
        if (session == null || session.editor == null || session.selectedKey == null) {
            event.reply("This setup session expired or isn't yours. Run `/setup` again.").setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.BUTTON_REJECTION)).queue();
            return;
        }
        touch(session);
        var input = event.getValue("name");
        try {
            session.editor.rename(session.selectedKey, input == null ? null : input.getAsString());
        } catch (IllegalArgumentException e) {
            event.reply("That name can't be used: " + e.getMessage() + ".").setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.ERROR)).queue();
            return;
        }
        showEdit(event, session);
    }

    /** Opens the draft for the theme on screen: a shipped theme, or the base of the saved custom layout. @return a problem, or null */
    private String openEditor(Guild guild, Session session) {
        String raw = service.customThemes().raw(guild.getId());
        String baseId = session.themeId;
        if (CustomTheme.ID.equals(baseId)) {
            if (raw == null) return "This server has no saved custom layout.";
            try {
                baseId = CustomTheme.decode(raw).baseId();
            } catch (IllegalArgumentException e) {
                return "The saved custom layout is damaged: " + e.getMessage() + ".";
            }
        }
        Theme base = null;
        for (Theme theme : themes.get()) if (theme.id().equals(baseId)) base = theme;
        if (base == null) return "That theme doesn't exist any more.";
        touch(session);
        session.editor = CustomThemeEditor.open(base, raw);
        session.page = 0;
        session.selectedKey = null;
        session.flash = session.editor.notice();
        return null;
    }

    private void editButton(ButtonInteractionEvent event, Guild guild, Session session, String action) {
        CustomThemeEditor editor = session.editor;
        if (editor == null) {
            event.reply("This customize screen is closed. Pick a theme and press Customize again.").setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.BUTTON_REJECTION)).queue();
            return;
        }
        touch(session);
        String key = session.selectedKey;
        switch (action) {
            case "toggle" -> {
                if (key != null) editor.toggleRemoved(key);
            }
            case "rename" -> {
                if (key == null) break;
                TextInput name = TextInput.create("name", "New name", TextInputStyle.SHORT)
                        .setRequiredRange(1, 100).setValue(editor.item(key).name()).build();
                event.replyModal(Modal.create(EDIT + "rename", "Rename").addComponents(ActionRow.of(name)).build()).queue();
                return;
            }
            case "clearname" -> {
                if (key != null) editor.clearRename(key);
            }
            case "prev" -> session.page = Math.max(0, session.page - 1);
            case "next" -> session.page = Math.min(editor.pageCount() - 1, session.page + 1);
            case "reset" -> editor.reset();
            case "forget" -> {
                service.customThemes().clear(guild.getId());
                if (CustomTheme.ID.equals(session.themeId)) session.themeId = null;
                session.flash = "The saved layout was forgotten. Servers already built from it are not touched.";
            }
            case "save" -> {
                try {
                    service.customThemes().save(guild.getId(), editor.toCustomTheme());
                } catch (IllegalArgumentException e) {
                    event.reply("That layout can't be saved: " + e.getMessage() + ".").setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.ERROR)).queue();
                    return;
                }
                session.themeId = CustomTheme.ID;
                session.editor = null;
                Theme saved = service.resolveTheme(guild.getId(), session.themeId, themes.get()).theme();
                session.features = saved == null ? new LinkedHashSet<>() : new LinkedHashSet<>(featuresOf(saved));
                showPreview(event, guild, session);
                return;
            }
            case "discard" -> {
                session.editor = null;
                if (session.themeId == null || service.resolveTheme(guild.getId(), session.themeId, themes.get()).theme() == null) {
                    event.editMessageEmbeds(home(guild)).setComponents(List.of(ActionRow.of(themeMenu(guild)))).queue();
                } else {
                    showPreview(event, guild, session);
                }
                return;
            }
            default -> { }
        }
        showEdit(event, session);
    }

    private static void touch(Session session) {
        session.expires = Instant.now().plusSeconds(SESSION_SECONDS);
    }

    private void showEdit(IMessageEditCallback event, Session session) {
        List<ActionRow> rows = new ArrayList<>();
        MessageEmbed embed = editEmbed(session, rows);
        event.editMessageEmbeds(embed).setComponents(rows).queue();
    }

    private MessageEmbed editEmbed(Session session, List<ActionRow> rows) {
        CustomThemeEditor editor = session.editor;
        session.page = Math.max(0, Math.min(session.page, editor.pageCount() - 1));
        List<CustomThemeEditor.Item> page = editor.page(session.page);
        CustomThemeEditor.Preview preview = editor.preview();

        StringBuilder list = new StringBuilder();
        StringSelectMenu.Builder menu = StringSelectMenu.create(EDIT + "item").setPlaceholder("Pick an item to change");
        for (CustomThemeEditor.Item item : page) {
            String label = CustomThemeEditor.label(item);
            list.append(item.key().equals(session.selectedKey) ? "▶ " : "• ").append(label).append('\n');
            menu.addOptions(SelectOption.of(label, item.key()).withDefault(item.key().equals(session.selectedKey)));
        }
        EmbedBuilder embed = EmbedUtil.base().setTitle("Customize: " + editor.base().name())
                .setDescription(list.toString())
                .addField("Your changes", editor.summary(), false)
                .setFooter("Page " + (session.page + 1) + " of " + editor.pageCount() + "  •  Roles first, then each category with its channels");
        if (preview.problem() != null) embed.addField("⚠️ Can't be saved yet", trim(preview.problem(), 300), false);
        if (session.flash != null) {
            embed.addField("Note", trim(session.flash, 300), false);
            session.flash = null;
        }

        boolean picked = session.selectedKey != null;
        boolean renamed = picked && editor.item(session.selectedKey).renamed();
        rows.add(ActionRow.of(menu.build()));
        rows.add(ActionRow.of(
                Button.primary(EDIT + "toggle", picked && editor.item(session.selectedKey).removed() ? "Put back" : "Leave out").withDisabled(!picked),
                Button.primary(EDIT + "rename", "Rename...").withDisabled(!picked),
                Button.secondary(EDIT + "clearname", "Reset name").withDisabled(!renamed),
                Button.secondary(EDIT + "prev", "Previous page").withDisabled(session.page == 0),
                Button.secondary(EDIT + "next", "Next page").withDisabled(session.page >= editor.pageCount() - 1)));
        rows.add(ActionRow.of(
                Button.success(EDIT + "save", "Save and review").withDisabled(preview.problem() != null || editor.isUnchanged()),
                Button.secondary(EDIT + "reset", "Reset all").withDisabled(editor.isUnchanged()),
                Button.danger(EDIT + "forget", "Forget saved layout").withDisabled(!service.customThemes().has(session.guildId)),
                Button.secondary(EDIT + "discard", "Discard changes")));
        return embed.build();
    }

    // --- screens -----------------------------------------------------------------------------------

    private MessageEmbed home(Guild guild) {
        EmbedBuilder embed = EmbedUtil.base().setTitle("🧙 Minecord setup");
        StringBuilder text = new StringBuilder();
        if (service.isConfigured(guild.getId())) {
            text.append("This server was already set up with the **").append(service.themeOf(guild.getId()))
                    .append("** theme. Running it again is safe: it only adds what's missing and never overwrites your settings.\n\n");
        } else {
            text.append("I'll build roles, categories and channels for your Minecraft community and wire them up. ")
                    .append("You'll see a preview first. Nothing is ever deleted or renamed.\n\n");
        }
        for (Theme theme : themes.get()) {
            text.append("**").append(theme.name()).append("** - ").append(theme.description()).append('\n');
        }
        if (service.customThemes().has(guild.getId())) {
            text.append("**Custom layout** - your saved layout for this server\n");
        }
        text.append("\nAfter picking a theme you can press **Customize** to leave items out or rename them.");
        return embed.setDescription(text.toString()).setFooter("Pick a theme below").build();
    }

    private StringSelectMenu themeMenu(Guild guild) {
        StringSelectMenu.Builder menu = StringSelectMenu.create(P + ":theme").setPlaceholder("Choose a theme");
        for (Theme theme : themes.get()) {
            menu.addOptions(SelectOption.of(theme.name(), theme.id())
                    .withDescription(SlashText.fit("theme " + theme.id(), theme.description(), message -> System.err.println("[Minecord] " + message))));
        }
        if (service.customThemes().has(guild.getId())) {
            menu.addOptions(SelectOption.of("Custom layout", CustomTheme.ID)
                    .withDescription(SlashText.fit("theme custom", "Your saved layout for this server", message -> System.err.println("[Minecord] " + message))));
        }
        return menu.build();
    }

    private <E extends IMessageEditCallback & IReplyCallback> void showPreview(E event, Guild guild, Session session) {
        ThemeResolver resolved = service.resolveTheme(guild.getId(), session.themeId, themes.get());
        Theme theme = resolved.theme();
        if (theme == null) {
            event.reply(resolved.problem()).setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.ERROR)).queue();
            return;
        }
        List<ActionRow> rows = new ArrayList<>();
        MessageEmbed embed = previewEmbed(guild, theme, session, rows);
        event.editMessageEmbeds(embed).setComponents(rows).queue();
    }

    private MessageEmbed previewEmbed(Guild guild, Theme theme, Session session, List<ActionRow> rows) {
        SetupPlanner.Plan plan = SetupPlanner.plan(theme, session.features, ServerBuilder.existingOf(guild));
        List<String> missing = ServerBuilder.missingPermissions(guild);
        SetupPreflight.Result check = SetupPreflight.check(plan, facts(guild));

        EmbedBuilder embed = EmbedUtil.base().setTitle("Preview: " + theme.name())
                .setDescription(theme.description() + "\n\n" + SetupPlanner.preview(plan, 3000))
                .addField("Summary", plan.toCreate() + " to create, " + plan.reused() + " already exist and will be reused", false)
                .addField("My permissions", missing.isEmpty() ? "✅ I have everything I need"
                        : "❌ Missing: " + String.join(", ", missing) + "\nGive my role these in Server Settings > Roles, then pick the theme again.", false)
                .setFooter("➕ new   ♻️ already there");
        if (!check.blockers().isEmpty()) {
            embed.addField("❌ Build is off", PreflightView.bullets("•", check.blockers(), PreflightView.FIELD_MAX)
                    + "\nFix this, then pick the theme again.", false);
        }
        if (!check.warnings().isEmpty()) {
            embed.addField("⚠️ Read before building", PreflightView.bullets("•", check.warnings(), PreflightView.FIELD_MAX), false);
        }

        List<String> available = featuresOf(theme);
        if (!available.isEmpty()) {
            StringSelectMenu.Builder menu = StringSelectMenu.create(P + ":features")
                    .setPlaceholder("Optional parts").setMinValues(0).setMaxValues(available.size());
            for (String feature : available) {
                menu.addOptions(SelectOption.of(featureLabel(feature), feature).withDefault(session.features.contains(feature)));
            }
            rows.add(ActionRow.of(menu.build()));
        }
        Button build = Button.success(P + ":build", "Build it").withDisabled(!missing.isEmpty() || !check.ok());
        rows.add(ActionRow.of(build, Button.primary(P + ":customize", "Customize"), Button.secondary(P + ":back", "Back"), Button.danger(P + ":cancel", "Cancel")));
        return embed.build();
    }

    private MessageEmbed summary(Theme theme, ServerBuilder.Result result, List<String> configured) {
        EmbedBuilder embed = EmbedUtil.base().setTitle(SummaryView.title(result.clean(), theme.name()));
        for (SummaryView.Field field : SummaryView.fields(result.created(), result.reused(), configured, result.failed(), result.skipped())) {
            embed.addField(field.name(), field.value(), false);
        }
        embed.setFooter(SummaryView.FOOTER);
        return embed.build();
    }

    /**
     * Delivers the final summary. The wizard is private, so it goes private first: edit the progress message, else a
     * private follow-up on the same interaction, else a direct message. Only when all three fail does a short notice
     * (counts, no item names) go into the channel, so the admin is never left waiting on a build that already ended.
     */
    private static void deliver(ButtonInteractionEvent event, MessageEmbed summary, String mention, ServerBuilder.Result result) {
        event.getHook().editOriginalEmbeds(summary).setComponents(List.of()).queue(ok -> { }, editError ->
                event.getHook().sendMessageEmbeds(summary).setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.SETUP_WIZARD)).queue(ok -> { }, followUpError ->
                        event.getUser().openPrivateChannel().queue(
                                dm -> dm.sendMessageEmbeds(summary).queue(ok -> { }, dmError -> notifyChannel(event, mention, result)),
                                dmError -> notifyChannel(event, mention, result))));
    }

    private static void notifyChannel(ButtonInteractionEvent event, String mention, ServerBuilder.Result result) {
        event.getChannel().sendMessage(SummaryView.fallbackNotice(mention, result == null ? 0 : result.created().size(),
                result == null ? 0 : result.failed().size(), result == null ? 0 : result.skipped().size())).queue(ok -> { }, err -> { });
    }

    // --- helpers -----------------------------------------------------------------------------------

    private boolean allowed(Member member) {
        return member.isOwner() || member.hasPermission(Permission.ADMINISTRATOR) || ownerIds.contains(member.getId());
    }

    /** The caller's live session, or null if there is none, it expired, or they may not use the wizard. */
    private Session checked(String userId, Guild guild, Member member) {
        if (guild == null || member == null || !allowed(member) || !member.getId().equals(userId)) return null;
        Session session = sessions.get(key(guild, member));
        if (session == null || session.expires.isBefore(Instant.now())) {
            sessions.remove(key(guild, member));
            return null;
        }
        return session;
    }

    private static String key(Guild guild, Member member) {
        return guild.getId() + ":" + member.getId();
    }

    /** Which optional parts this theme actually contains. */
    static List<String> featuresOf(Theme theme) {
        List<String> found = new ArrayList<>();
        for (String feature : Theme.FEATURES) {
            boolean used = theme.categories().stream().anyMatch(c -> feature.equals(c.feature())
                    || c.channels().stream().anyMatch(ch -> feature.equals(ch.feature())));
            if (used) found.add(feature);
        }
        return found;
    }

    private static String featureLabel(String feature) {
        return switch (feature) {
            case "voice" -> "Voice channels";
            case "bridge" -> "Minecraft chat bridge channel";
            case "tickets" -> "Tickets channel";
            case "suggestions" -> "Suggestions channel";
            default -> feature;
        };
    }

    /** Cuts an embed line (not a Discord description: those go through {@code SlashText.fit}). */
    private static String trim(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
