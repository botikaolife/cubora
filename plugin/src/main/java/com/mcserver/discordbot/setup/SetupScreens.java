package com.mcserver.discordbot.setup;

import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.selections.EntitySelectMenu;
import net.dv8tion.jda.api.components.selections.SelectOption;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.emoji.Emoji;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

/** Draws the screens of {@code /setup}. Shows a {@link SetupSession}, never changes it. */
final class SetupScreens {

    /** Every component id is {@code mcsetup:<session>:<action>}. */
    static final String PREFIX = "mcsetup:";
    /** The button under the message of a server that was built by itself; it belongs to no session. */
    static final String OPEN = PREFIX + "open";
    /** The answers to "Do you want me to build your Discord server?"; they belong to no session either. */
    static final String YES = PREFIX + "yes";
    static final String NO = PREFIX + "no";
    /** Discord allows this many options in one menu. */
    private static final int MENU_MAX = 25;

    record Screen(MessageEmbed embed, List<ActionRow> rows) { }

    private final ThemeLoader.Library library;

    SetupScreens(ThemeLoader.Library library) {
        this.library = library;
    }

    /** @param draft what the build would do; only the REVIEW step needs it */
    Screen draw(SetupSession s, SetupRunner.Draft draft) {
        return switch (s.step) {
            case WHO -> who(s);
            case SIZE -> size(s);
            case USES -> uses(s);
            case LOOK -> look(s);
            case REVIEW -> review(s, draft);
            case OLD -> old(s);
            case CUSTOMIZE -> customize(s);
        };
    }

    // --- the questions -----------------------------------------------------------------------------

    private Screen who(SetupSession s) {
        StringBuilder text = new StringBuilder("I'll build this Discord server for you. Four short questions, then you see it before anything is made.\n");
        List<Button> buttons = new ArrayList<>();
        for (Blueprint.Audience a : Blueprint.Audience.values()) {
            text.append("\n").append(a.emoji()).append(" **").append(a.label()).append("**\n").append(a.about()).append("\n");
            buttons.add(choice(s, "who." + a.key(), a.label(), a.emoji(), s.reviewed && s.choices.audience() == a));
        }
        return screen(s, 1, "Who is it for?", text, List.of(ActionRow.of(buttons), nav(s, null)));
    }

    private Screen size(SetupSession s) {
        StringBuilder text = new StringBuilder("A guess is fine. You can change it whenever you grow.\n");
        List<Button> buttons = new ArrayList<>();
        for (Blueprint.Size z : Blueprint.Size.values()) {
            text.append("\n").append(z.emoji()).append(" **").append(z.label()).append("**\n").append(z.about()).append("\n");
            buttons.add(choice(s, "size." + z.key(), z.label(), z.emoji(), s.reviewed && s.choices.size() == z));
        }
        return screen(s, 2, "How many people?", text, List.of(ActionRow.of(buttons), nav(s, "back.who")));
    }

    private Screen uses(SetupSession s) {
        StringBuilder text = new StringBuilder("The usual ones for you are already ticked. Open the list to change them.\n\n");
        StringSelectMenu.Builder menu = StringSelectMenu.create(id(s, "uses")).setPlaceholder("Nothing extra")
                .setMinValues(0).setMaxValues(Blueprint.USES.size());
        for (Blueprint.Use use : Blueprint.USES) {
            boolean on = s.choices.uses().contains(use.key());
            text.append(on ? "✅ " : "▫️ ").append("**").append(use.label()).append("**  ").append(use.about()).append('\n');
            menu.addOptions(SelectOption.of(use.label(), use.key()).withEmoji(Emoji.fromUnicode(use.emoji())).withDescription(use.about()).withDefault(on));
        }
        return screen(s, 3, "What will you use?", text, List.of(ActionRow.of(menu.build()),
                nav(s, s.reviewed ? null : "back.size", Button.success(id(s, "uses-done"), s.reviewed ? "Done" : "Next"))));
    }

    private Screen look(SetupSession s) {
        StringBuilder text = new StringBuilder("This is how the **general** channel looks in each one. Pick yours from the list.\n\n");
        StringSelectMenu.Builder menu = StringSelectMenu.create(id(s, "look")).setPlaceholder("Pick one");
        int left = MENU_MAX;
        for (Look look : library.looks()) {
            if (left-- <= 0) break;
            String sample = Blueprint.sample(look);
            String line = (look.id().equals(s.choices.look()) ? "✅ " : "▫️ ") + "`" + sample + "`\n\n";
            if (text.length() + line.length() <= MessageEmbed.DESCRIPTION_MAX_LENGTH) text.append(line);
            menu.addOptions(option(sample, look.id(), look.name(), s.choices.look()));
        }
        for (Theme layout : library.layouts()) {
            if (left-- <= 0) break;
            String line = "📄 **" + layout.name() + "**\nYour own layout: " + layout.description() + "\n\n";
            if (text.length() + line.length() <= MessageEmbed.DESCRIPTION_MAX_LENGTH) text.append(line);
            menu.addOptions(option(layout.name(), layout.id(), layout.description(), s.choices.look()));
        }
        return screen(s, 4, "How should it look?", text, List.of(ActionRow.of(menu.build()), nav(s, s.reviewed ? null : "back.uses")));
    }

    private static SelectOption option(String name, String value, String description, String current) {
        SelectOption option = SelectOption.of(name, value).withDefault(value.equals(current));
        return description.isBlank() ? option : option.withDescription(cut(description, SelectOption.DESCRIPTION_MAX_LENGTH));
    }

    // --- the preview -------------------------------------------------------------------------------

    private Screen review(SetupSession s, SetupRunner.Draft draft) {
        SetupPlanner.Plan plan = draft.plan();
        SetupChoices c = s.choices;
        Look look = library.look(c.look());
        boolean marks = plan.reused() + plan.restyled() > 0;

        EmbedBuilder embed = base(s).setTitle((look == null ? "📄 " : look.emoji() + " ") + "This is what I'll build")
                .setDescription("**" + plan.theme().name() + "**" + (look == null ? "" : ", for " + lower(c.audience().label()) + ", " + lower(c.size().label()))
                        + "\n\n" + SetupPlanner.preview(plan, 3500));
        if (marks) embed.setFooter("➕ new   ✏️ gets a new name   ♻️ stays as it is");
        SetupPlanner.Item chat = plan.item(Blueprint.CHAT);
        boolean askChat = look != null && c.uses().contains("bridge") && chat != null && !draft.untouched();
        if (askChat) {
            embed.addField("💬 One chat for Discord and Minecraft", chat.match() == null
                    ? "I'll make a new channel for it. Do you already have one? Pick it below."
                    : "I'll use <#" + chat.match().id() + ">. Is that not your main chat? Pick the right one below.", false);
        }
        if (!draft.old().isEmpty()) {
            embed.addField("🧹 Old channels", "There are things here that are no part of this. I'll show you the list and ask before I delete any.", false);
        }
        if (!draft.ready()) embed.addField("❌ I can't build yet", PreflightView.bullets("•", draft.problems(), PreflightView.FIELD_MAX), false);
        if (!draft.check().warnings().isEmpty()) {
            embed.addField("⚠️ Good to know", PreflightView.bullets("•", draft.check().warnings(), PreflightView.FIELD_MAX), false);
        }

        List<ActionRow> rows = new ArrayList<>();
        if (askChat) {
            EntitySelectMenu.Builder menu = EntitySelectMenu.create(id(s, "chat"), EntitySelectMenu.SelectTarget.CHANNEL)
                    .setChannelTypes(ChannelType.TEXT).setPlaceholder("The chat you share with Minecraft");
            if (chat.match() != null) menu.setDefaultValues(EntitySelectMenu.DefaultValue.channel(chat.match().id()));
            rows.add(ActionRow.of(menu.build()));
        }
        rows.add(ActionRow.of(
                Button.success(id(s, "build"), "Build it").withEmoji(Emoji.fromUnicode("✨")).withDisabled(!draft.ready()),
                Button.primary(id(s, "go.look"), "Theme"),
                Button.primary(id(s, "go.customize"), "Customize"),
                Button.danger(id(s, "cancel"), "Cancel")));
        List<Button> more = new ArrayList<>();
        if (look != null) {
            more.add(Button.secondary(id(s, "go.who"), "Who it's for"));
            more.add(Button.secondary(id(s, "go.size"), "How many people"));
            more.add(Button.secondary(id(s, "go.uses"), "What you use"));
        }
        if (s.restyleFound) more.add(Button.secondary(id(s, "restyle"), "Keep my old names"));
        else if (plan.reused() > 0) more.add(Button.secondary(id(s, "restyle"), "Rename my old channels too"));
        more.add(Button.secondary(id(s, "address"), "Server address"));
        if (!more.isEmpty()) rows.add(ActionRow.of(more));
        return new Screen(embed.build(), rows);
    }

    // --- the old channels ----------------------------------------------------------------------------

    private Screen old(SetupSession s) {
        StringBuilder text = new StringBuilder("These are no part of the new server. **Delete** removes them for good, with every message in them.\n\n");
        for (OldThings.Old one : s.listed) text.append(OldThings.line(one));
        if (s.oldTotal > s.listed.size()) {
            text.append("\n").append(s.oldTotal - s.listed.size()).append(" more do not fit here and will stay. Run `/setup` again for the rest.");
        }
        EmbedBuilder embed = base(s).setTitle("🧹 What about the old ones?").setDescription(text.toString())
                .setFooter("Deleting can't be undone. I build the new channels first.");
        return new Screen(embed.build(), List.of(ActionRow.of(
                Button.success(id(s, "old.keep"), "Keep them and build"),
                Button.danger(id(s, "old.delete"), "Delete these " + s.listed.size() + " and build").withDisabled(s.listed.isEmpty()),
                Button.secondary(id(s, "old.roles"), s.oldRoles ? "Leave out the roles" : "Old roles too"),
                Button.secondary(id(s, "go.review"), "Back"))));
    }

    // --- customize ---------------------------------------------------------------------------------

    private Screen customize(SetupSession s) {
        CustomThemeEditor editor = s.editor;
        CustomThemeEditor.Preview preview = editor.preview();
        List<CustomThemeEditor.Item> items = editor.itemsIn(s.section);
        List<CustomThemeEditor.Item> shown = items.subList(0, Math.min(items.size(), MENU_MAX));

        StringSelectMenu.Builder sections = StringSelectMenu.create(id(s, "section")).setPlaceholder("Where?");
        for (CustomThemeEditor.Item section : editor.sections().stream().limit(MENU_MAX).toList()) {
            sections.addOptions(SelectOption.of(cut(section.name(), SelectOption.LABEL_MAX_LENGTH), section.key()).withDefault(section.key().equals(s.section)));
        }
        StringSelectMenu.Builder menu = StringSelectMenu.create(id(s, "item")).setPlaceholder("Pick what to change");
        StringBuilder text = new StringBuilder("Pick something, then rename it or leave it out.\n\n");
        for (CustomThemeEditor.Item item : shown) {
            String label = CustomThemeEditor.label(item);
            text.append(item.key().equals(s.selected) ? "👉 " : "").append(item.gone() ? "~~" + item.name() + "~~" : label).append('\n');
            menu.addOptions(SelectOption.of(label, item.key()).withDefault(item.key().equals(s.selected)));
        }
        EmbedBuilder embed = base(s).setTitle("🎨 Make it yours").setDescription(cut(text.toString(), 4000)).setFooter(editor.summary());
        if (preview.problem() != null) embed.addField("⚠️ This can't be built", cut(preview.problem(), 300), false);

        CustomThemeEditor.Item picked = s.selected == null ? null : editor.item(s.selected);
        return new Screen(embed.build(), List.of(ActionRow.of(sections.build()), ActionRow.of(menu.build()), ActionRow.of(
                Button.primary(id(s, "rename"), "Rename").withDisabled(picked == null || picked.gone()),
                Button.primary(id(s, "toggle"), picked != null && picked.removed() ? "Put back" : "Leave out").withDisabled(picked == null || picked.removedByParent()),
                Button.secondary(id(s, "undo"), "Undo all").withDisabled(editor.isUnchanged()),
                Button.success(id(s, "customize-done"), "Done").withDisabled(preview.problem() != null))));
    }

    // --- helpers -----------------------------------------------------------------------------------

    static String id(SetupSession s, String action) {
        return PREFIX + s.id + ":" + action;
    }

    private EmbedBuilder base(SetupSession s) {
        Look look = library.look(s.choices.look());
        EmbedBuilder embed = EmbedUtil.base().setTimestamp(null);
        return look == null ? embed : embed.setColor(new Color(look.color()));
    }

    private Screen screen(SetupSession s, int number, String title, StringBuilder text, List<ActionRow> rows) {
        EmbedBuilder embed = base(s).setTitle(title).setDescription(text.toString());
        if (!s.reviewed) embed.setFooter("Question " + number + " of 4");
        return new Screen(embed.build(), rows);
    }

    private static Button choice(SetupSession s, String action, String label, String emoji, boolean current) {
        Button button = current ? Button.success(id(s, action), label) : Button.primary(id(s, action), label);
        return button.withEmoji(Emoji.fromUnicode(emoji));
    }

    /** The bottom row: the way on, the way back and Cancel. After the preview was seen, back always means the preview. */
    private static ActionRow nav(SetupSession s, String back, Button... first) {
        List<Button> buttons = new ArrayList<>(List.of(first));
        if (s.reviewed) buttons.add(Button.secondary(id(s, "go.review"), "Back to the preview"));
        else if (back != null) buttons.add(Button.secondary(id(s, back), "Back"));
        buttons.add(Button.secondary(id(s, "cancel"), "Cancel"));
        return ActionRow.of(buttons);
    }

    private static String lower(String label) {
        return Character.toLowerCase(label.charAt(0)) + label.substring(1);
    }

    private static String cut(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
