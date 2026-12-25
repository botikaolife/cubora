package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.admin.ServerBridge;
import com.mcserver.discordbot.admin.Tier;
import com.mcserver.discordbot.commands.AutoCompletes;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.game.worlds.WorldsModule;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.settings.FeatureList;
import com.mcserver.discordbot.settings.ModuleManager;
import com.mcserver.discordbot.settings.SettingDefinition;
import com.mcserver.discordbot.settings.SettingType;
import com.mcserver.discordbot.settings.SettingsAdmin;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.selections.SelectOption;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.CommandAutoCompleteInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;
import net.dv8tion.jda.api.interactions.InteractionHook;
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback;
import net.dv8tion.jda.api.interactions.commands.Command;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.modals.Modal;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * {@code /settings}: the features of the Minecraft server and the settings of each world, from Discord. It writes the
 * same values as the game's {@code /settings} and the launcher. Everyone who uses it needs the admin tier, checked
 * again on every click, and the features in {@link #GUARDED} can only be looked at.
 */
public final class SettingsOnDiscord implements CrossCommand, SlashCapable, AutoCompletes, Interactions.Handler {

    static final String KEY = "set";

    /**
     * Features that decide who may do what, run commands, or hold what players trust the server with. An admin of the
     * Discord server must not be able to give themselves more than the owner did, so only the launcher, the game and
     * the console change these.
     */
    static final Set<String> GUARDED = Set.of("remote", "ranksync", "modsync", "discordmoney", "accounts", "discordsettings", "groups", "luckperms",
            "security", "privacy", "mydata", "staff", "customcommands", "automation", "autocast", "menus", "bundles", "api", "vault", "joinguard", "datamove", "backups", "login");

    /** Single settings like that, in features that are otherwise free: the console channel shows the whole server console. */
    static final Set<String> GUARDED_SETTINGS = Set.of("bridge.console");

    /** Discord's limits for a menu: how many lines, and how long each text in it. */
    private static final int PER_MENU = 25;
    private static final int TEXT = 100;
    private static final String SERVER = "server";

    private record Screen(MessageEmbed embed, List<ActionRow> rows) { }

    /** One line of a menu. */
    private record Line(String value, String name, String about, String emoji) { }

    private final CrossContext ctx;
    private final AtomicLong drawn = new AtomicLong();

    public SettingsOnDiscord(CrossContext ctx) {
        this.ctx = ctx;
    }

    @Override public String getName() { return "settings"; }
    @Override public String getDescription() { return "Staff: features and settings of the Minecraft server and its worlds"; }
    @Override public String getUsage() { return "/settings [feature]"; }
    @Override public String getExample() { return "/settings feature:Homes"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public CommandData getSlashData() {
        return Commands.slash("settings", getDescription()).addOptions(
                new OptionData(OptionType.STRING, "feature", "Go straight to one feature", false, true).setMaxLength(60));
    }

    @Override
    public void complete(CommandAutoCompleteInteractionEvent event) {
        String typed = event.getFocusedOption().getValue().toLowerCase(Locale.ROOT);
        event.replyChoices(FeatureList.categories(admin().registry()).stream().flatMap(c -> c.features().stream())
                .filter(f -> f.name().toLowerCase(Locale.ROOT).contains(typed) || f.id().contains(typed)).limit(PER_MENU)
                .map(f -> new Command.Choice(f.name(), f.id())).toList()).queue(ok -> { }, err -> { });
    }

    // ---- where people come in ------------------------------------------------------------------------------------------

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = ctx.guildOf(event, CrossModules.SETTINGS);
        if (guild == null || !allowed(event)) return;
        String feature = event.getOption("feature", OptionMapping::getAsString);
        event.deferReply(true).queue(ok -> { }, err -> { });
        draw(event.getHook(), () -> {
            if (feature == null) return root(null);
            String id = find(feature);
            return id == null ? root("❌ There is no feature called " + CrossContext.clip(feature.replace("`", ""), 60) + ".") : feature(id, null);
        });
    }

    @Override
    public void button(ButtonInteractionEvent event, String[] args) {
        if (args.length < 2 || !allowed(event)) return;
        event.deferEdit().queue(ok -> { }, err -> { });
        draw(event.getHook(), () -> switch (args[0]) {
            case "cat" -> category(args[1], null);
            case "cats" -> categories(null);
            case "world" -> world(args[1], null);
            case "on", "off" -> change(event, args[1], admin().module(args[1]).enabledKey(), Boolean.toString(args[0].equals("on")));
            default -> root(null);
        });
    }

    @Override
    public void select(StringSelectInteractionEvent event, String[] args) {
        if (args.length < 2 || event.getValues().isEmpty() || !allowed(event)) return;
        String picked = event.getValues().get(0);
        String where = args[1];
        if (args[0].equals("option")) {
            SettingDefinition def = admin().definition(picked);
            if (def != null && def.type() != SettingType.BOOLEAN && !GUARDED.contains(def.moduleId()) && !GUARDED_SETTINGS.contains(picked)) {
                event.replyModal(form(def)).queue(ok -> { }, err -> { });
                return;
            }
        }
        event.deferEdit().queue(ok -> { }, err -> { });
        draw(event.getHook(), () -> switch (args[0]) {
            case "scope" -> picked.equals(SERVER) ? categories(null) : world(picked, null);
            case "cat" -> category(picked, null);
            case "feature" -> feature(picked, null);
            case "option" -> change(event, where, picked, null);
            case "rule" -> rule(event, where, picked);
            case "pick" -> inWorld(event, where, args[2], picked);
            case "works" -> inWorld(event, where, picked, null);
            default -> root(null);
        });
    }

    @Override
    public void modal(ModalInteractionEvent event, String[] args) {
        if (args.length < 2 || !allowed(event)) return;
        var typed = event.getValue("value");
        SettingDefinition def = admin().definition(args[1]);
        if (typed == null || def == null) return;
        event.deferEdit().queue(ok -> { }, err -> { });
        draw(event.getHook(), () -> change(event, def.moduleId(), def.key(), typed.getAsString().trim()));
    }

    /** Checked on every click: the rank may be gone since the message was sent. */
    private boolean allowed(IReplyCallback event) {
        if (ctx.tier(event.getMember()).atLeast(Tier.ADMIN)) return true;
        Interactions.reply(event, CrossContext.needs(Tier.ADMIN));
        return false;
    }

    /** Builds the screen where Bukkit may be asked, and shows it in place of the one before. */
    private void draw(InteractionHook hook, Supplier<Screen> work) {
        ctx.run(() -> {
            try {
                Screen screen = ctx.bridge.callSyncBlocking(work);
                hook.editOriginalEmbeds(screen.embed()).setComponents(screen.rows()).queue(ok -> { }, err -> { });
            } catch (ServerBridge.ServerCallException e) {
                hook.sendMessage("The Minecraft server didn't answer in time. Open `/settings` again to see what is set.").setEphemeral(true).queue(ok -> { }, err -> { });
            } catch (RuntimeException e) {
                ctx.warn.accept("/settings on Discord failed: " + e);
                hook.sendMessage("Something went wrong. Open `/settings` again to see what is set.").setEphemeral(true).queue(ok -> { }, err -> { });
            }
        });
    }

    // ---- changing (on the main thread) ---------------------------------------------------------------------------------

    /** @param value null flips an on/off setting; an empty one goes back to the default */
    private Screen change(IReplyCallback event, String module, String key, String value) {
        SettingDefinition def = admin().definition(key);
        if (def == null || !def.moduleId().equals(module)) return root("❌ That setting is gone.");
        if (GUARDED_SETTINGS.contains(key)) return feature(module, "🔒 This setting can only be changed in the launcher or in Minecraft.");
        if (GUARDED.contains(module)) return feature(module, "🔒 " + FeatureList.of(admin().module(module)).name() + " can only be changed in the launcher or in Minecraft.");
        String actor = ctx.actorName(event.getUser());
        ModuleManager.Result result = value == null ? admin().adjust(key, 0, false, actor) : value.isEmpty() ? admin().reset(key, actor) : admin().set(key, value, actor);
        if (result.ok()) ctx.audit(event.getGuild(), event.getUser(), "settings", key, def.type() == SettingType.STRING ? "changed" : ctx.game.settings().get(key));
        return feature(module, said(result));
    }

    private Screen rule(IReplyCallback event, String world, String id) {
        WorldsModule.View view = view(world);
        WorldsModule.RuleView rule = view == null ? null : view.rules().stream().filter(r -> r.id().equals(id)).findFirst().orElse(null);
        if (rule == null) return root("❌ That world is not there any more.");
        if (rule.options().isEmpty()) return inWorld(event, world, id, rule.value().equals("on") ? "off" : "on");
        List<ActionRow> rows = new ArrayList<>(menus("pick", world, rule.name(), rule.options(),
                o -> new Line(o, rule.labels().getOrDefault(o, o), "", o.equals(rule.value()) ? "✅" : null), id));
        rows.add(ActionRow.of(back("world", world)));
        return new Screen(embed(view.name() + ": " + rule.name(), rule.about(), null), rows);
    }

    /** @param value null flips a feature */
    private Screen inWorld(IReplyCallback event, String world, String what, String value) {
        WorldsModule.View view = view(world);
        if (view == null) return root("❌ That world is not there any more.");
        String next = value;
        if (next == null) {
            WorldsModule.FeatureView f = view.features().stream().filter(one -> one.id().equals(what)).findFirst().orElse(null);
            if (f == null || f.locked()) return world(world, "❌ That can't be changed in this world.");
            next = f.on() ? "off" : "on";
        }
        ModuleManager.Result result = ctx.game.worlds().change(world, what, next, ctx.actorName(event.getUser()));
        if (result.ok()) ctx.audit(event.getGuild(), event.getUser(), "worlds.set", world, what + " = " + next);
        return world(world, said(result));
    }

    private static String said(ModuleManager.Result result) {
        return (result.ok() ? "✅ " : "❌ ") + result.message();
    }

    private Modal form(SettingDefinition def) {
        boolean text = def.type() == SettingType.STRING;
        String now = ctx.game.settings().get(def.key());
        TextInput.Builder input = TextInput.create("value", TextInputStyle.SHORT).setRequired(false)
                .setPlaceholder(cut(text ? "Empty: back to the default" : SettingsAdmin.rangeText(def)))
                .setMaxLength(text ? (int) Math.min(def.max(), TextInput.MAX_VALUE_LENGTH) : 20);
        if (!now.isEmpty()) input.setValue(now);
        return Modal.create(Interactions.id(KEY, "value", def.key()), CrossContext.clip(FeatureList.of(admin().module(def.moduleId())).name(), Modal.MAX_TITLE_LENGTH))
                .addComponents(Label.of(CrossContext.clip(def.key(), Label.LABEL_MAX_LENGTH), cut(def.description()), input.build())).build();
    }

    // ---- screens (on the main thread) ----------------------------------------------------------------------------------

    private Screen root(String said) {
        List<WorldsModule.View> worlds = ctx.game.worlds().views();
        if (worlds.isEmpty()) return categories(said);
        List<Line> lines = new ArrayList<>();
        lines.add(new Line(SERVER, "The whole server", "Features and their settings, for every world", "⚙️"));
        for (WorldsModule.View w : worlds) lines.add(new Line(w.id(), w.name(), "Rules and features of this world only", "🌍"));
        return new Screen(embed("Settings", "What do you want to set?\n\nChannels, roles and the rest of this Discord server: `/setup` and `/modules`.", said),
                menus("scope", "-", "Choose", lines, l -> l));
    }

    private Screen categories(String said) {
        List<ActionRow> rows = new ArrayList<>(menus("cat", "-", "Choose a category", FeatureList.categories(admin().registry()), c -> new Line(c.id(), c.name(), c.text(), null)));
        if (!ctx.game.worlds().views().isEmpty()) rows.add(ActionRow.of(back("root", "-")));
        return new Screen(embed("Settings of the whole server", "The same settings as in the launcher and with `/settings` in Minecraft.", said), rows);
    }

    private Screen category(String id, String said) {
        FeatureList.Category c = FeatureList.categories(admin().registry()).stream().filter(one -> one.id().equals(id)).findFirst().orElse(null);
        if (c == null) return categories(said);
        List<ActionRow> rows = new ArrayList<>(menus("feature", id, "Choose a feature", c.features(),
                f -> new Line(f.id(), f.name(), f.text(), GUARDED.contains(f.id()) ? "🔒" : light(admin().row(f.id()).status()))));
        rows.add(ActionRow.of(back("cats", "-")));
        return new Screen(embed(c.name(), c.text(), said), rows);
    }

    private Screen feature(String id, String said) {
        SettingsAdmin.ModuleRow row = admin().row(id);
        if (row == null) return categories(said);
        FeatureList.Feature words = FeatureList.of(row.module());
        String category = FeatureList.categories(admin().registry()).stream().filter(c -> c.features().contains(words)).findFirst().map(FeatureList.Category::id).orElse("other");
        boolean guarded = GUARDED.contains(id);
        StringBuilder text = new StringBuilder(words.text()).append("\n\n").append(light(row.status())).append(" **").append(SettingsAdmin.statusText(row.status())).append("**");
        if (guarded) text.append("\n🔒 This one can only be changed in the launcher or in Minecraft.");
        List<ActionRow> rows = new ArrayList<>();
        List<SettingsAdmin.SettingRow> settings = admin().settingsOf(id);
        if (guarded) {
            for (SettingsAdmin.SettingRow s : settings) text.append("\n`").append(s.def().key()).append("`: ").append(SettingsAdmin.displayValue(s.def(), s.value()));
        } else {
            rows.addAll(menus("option", id, "Change a setting", settings, s -> new Line(s.def().key(),
                    s.def().key().substring(s.def().key().indexOf('.') + 1) + ": " + SettingsAdmin.displayValue(s.def(), s.value()), s.def().description(),
                    s.def().type() != SettingType.BOOLEAN ? "✏️" : Boolean.parseBoolean(s.value()) ? "🟢" : "⚪")));
        }
        List<Button> buttons = new ArrayList<>();
        if (!guarded && row.status() != SettingsAdmin.Status.UNAVAILABLE) {
            buttons.add(row.enabled() ? Button.danger(id("off", id), "Turn off") : Button.success(id("on", id), "Turn on"));
        }
        buttons.add(back("cat", category));
        rows.add(ActionRow.of(buttons));
        return new Screen(embed(words.name(), text.toString(), said), rows);
    }

    private Screen world(String id, String said) {
        WorldsModule.View w = view(id);
        if (w == null) return root(said != null ? said : "❌ That world is not there any more.");
        List<ActionRow> rows = new ArrayList<>(menus("rule", id, "Rules of this world", w.rules(), r -> new Line(r.id(),
                r.name() + ": " + r.labels().getOrDefault(r.value(), r.value()), r.about(), !r.options().isEmpty() ? "✏️" : r.value().equals("on") ? "🟢" : "⚪")));
        rows.addAll(menus("works", id, "Features in this world", w.features(), f -> {
            FeatureList.Feature words = FeatureList.of(admin().module(f.id()));
            return new Line(f.id(), words.name() + ": " + (f.on() ? "on" : "off"), words.text(), f.locked() ? "🔒" : f.on() ? "🟢" : "⚪");
        }));
        rows.add(ActionRow.of(back("root", "-")));
        return new Screen(embed(w.name(), "Only this world. Choosing an on/off line turns it the other way.", said), rows);
    }

    // ---- pieces --------------------------------------------------------------------------------------------------------

    private SettingsAdmin admin() {
        return ctx.game.settingsAdmin();
    }

    private WorldsModule.View view(String id) {
        return ctx.game.worlds().views().stream().filter(w -> w.id().equals(id)).findFirst().orElse(null);
    }

    private String find(String typed) {
        return FeatureList.categories(admin().registry()).stream().flatMap(c -> c.features().stream())
                .filter(f -> f.id().equalsIgnoreCase(typed.trim()) || f.name().equalsIgnoreCase(typed.trim())).map(FeatureList.Feature::id).findFirst().orElse(null);
    }

    private static MessageEmbed embed(String title, String text, String said) {
        return new EmbedBuilder().setTitle(CrossContext.clip(title, MessageEmbed.TITLE_MAX_LENGTH)).setColor(0x5865F2)
                .setDescription(CrossContext.clip(said == null ? text : said + "\n\n" + text, 4000)).build();
    }

    /** As many menus as the list needs, at most four, so a row stays free for buttons. */
    private <T> List<ActionRow> menus(String action, String where, String hint, List<T> all, Function<T, Line> line, String... more) {
        List<ActionRow> rows = new ArrayList<>();
        for (int from = 0; from < all.size() && rows.size() < 4; from += PER_MENU) {
            StringSelectMenu.Builder menu = StringSelectMenu.create(id(action, where, more)).setPlaceholder(cut(from == 0 ? hint : hint + " (more)"));
            for (T one : all.subList(from, Math.min(all.size(), from + PER_MENU))) {
                Line l = line.apply(one);
                SelectOption option = SelectOption.of(cut(l.name()), l.value());
                if (!l.about().isEmpty()) option = option.withDescription(cut(l.about()));
                if (l.emoji() != null) option = option.withEmoji(net.dv8tion.jda.api.entities.emoji.Emoji.fromUnicode(l.emoji()));
                menu.addOptions(option);
            }
            rows.add(ActionRow.of(menu.build()));
        }
        return rows;
    }

    private Button back(String action, String where) {
        return Button.secondary(id(action, where), "Back");
    }

    /** Ends in a number that is new on every screen: with the same id, Discord would keep the last choice selected. */
    private String id(String action, String where, String... more) {
        List<Object> args = new ArrayList<>(List.of(action, where));
        args.addAll(List.of(more));
        args.add(Long.toString(drawn.incrementAndGet(), 36));
        return Interactions.id(KEY, args.toArray());
    }

    private static String light(SettingsAdmin.Status status) {
        return switch (status) {
            case ON -> "🟢";
            case OFF -> "⚪";
            case FAILED -> "🔴";
            case PENDING -> "🟡";
            case UNAVAILABLE -> "⚫";
        };
    }

    private static String cut(String text) {
        return CrossContext.clip(text, TEXT);
    }
}
