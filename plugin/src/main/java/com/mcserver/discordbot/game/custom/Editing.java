package com.mcserver.discordbot.game.custom;

import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.util.Confirm;
import com.mcserver.discordbot.game.util.Msg;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.permissions.Permissible;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/** What the commands for rules, custom commands, menus and bundles share: checked and audited changes to a file. */
final class Editing<T> {

    /** Needed to write, change or remove anything that runs commands. */
    static final String COMMANDS = "minecord.automation.commands";

    private final CustomFile<T> file;
    private final Templates templates;
    /** "rule", "command", "menu" or "bundle": the word in answers and the audit log. */
    private final String word;
    private final Function<T, List<Step>> steps;
    private final AuditLog audit;
    private final Runnable changed;
    private final Confirm confirm = new Confirm();

    Editing(CustomFile<T> file, Templates templates, String word, Function<T, List<Step>> steps, AuditLog audit, Runnable changed) {
        this.file = file;
        this.templates = templates;
        this.word = word;
        this.steps = steps;
        this.audit = audit;
        this.changed = changed;
    }

    /** Whether a name is an item of this server version. */
    static boolean isItem(String name) {
        Material m = Material.matchMaterial(name);
        return m != null && m.isItem();
    }

    private boolean powerful(T entry) {
        return entry != null && Step.runsCommands(steps.apply(entry));
    }

    private void allowed(Permissible who, T entry) {
        if (powerful(entry) && !who.hasPermission(COMMANDS)) throw new IllegalArgumentException("it runs commands, and you need the permission " + COMMANDS + " to change that");
    }

    boolean may(Permissible who, T entry) {
        return !powerful(entry) || who.hasPermission(COMMANDS);
    }

    /** Makes the change and says how it went. Null when it was refused. */
    T change(CommandSender by, String id, boolean create, String what, Consumer<ConfigurationSection> change) {
        try {
            T after = file.edit(id, create, change, (before, now) -> {
                if (before == null && !create && !by.hasPermission(COMMANDS)) throw new IllegalArgumentException("it can't be read right now; fix it in the file first");
                allowed(by, before);
                allowed(by, now);
            });
            audit.record(by.getName(), "custom." + word, id, what);
            changed.run();
            return after;
        } catch (IllegalArgumentException e) {
            Msg.err(by, "Not changed: " + e.getMessage() + ".");
            return null;
        }
    }

    boolean delete(CommandSender by, String id) {
        try {
            if (file.get(id) == null && !file.problems().containsKey(id)) throw new IllegalArgumentException("there is none called " + id);
            allowed(by, file.get(id));
            if (!confirm.check(by.getName(), id)) {
                Msg.info(by, "This removes the " + word + " " + id + ". Do it again within 30 seconds to confirm.");
                return false;
            }
            file.delete(id);
            audit.record(by.getName(), "custom." + word, id, "deleted");
            changed.run();
            Msg.ok(by, "Deleted the " + word + " " + id + ".");
            return true;
        } catch (IllegalArgumentException e) {
            Msg.err(by, "Not deleted: " + e.getMessage() + ".");
            return false;
        }
    }

    /** A new entry with the values of another one. */
    T copy(CommandSender by, String from, String to) {
        Map<String, Object> values;
        try {
            values = file.values(from);
        } catch (IllegalArgumentException e) {
            Msg.err(by, "Not copied: " + e.getMessage() + ".");
            return null;
        }
        if (values == null) {
            Msg.err(by, "There is no " + word + " called " + from + ".");
            return null;
        }
        return change(by, to, true, "copied from " + from, s -> CustomFile.fill(s, values));
    }

    /** {@code template}: lists them, makes an entry from one, or keeps an entry as one. Null when nothing was made. */
    T template(CommandSender by, String command, String[] args) {
        String kind = word + "s";
        if (args.length >= 3 && args[1].equalsIgnoreCase("save")) {
            try {
                Map<String, Object> values = file.values(args[2]);
                if (values == null) throw new IllegalArgumentException("there is no " + word + " called " + args[2]);
                allowed(by, file.get(args[2]));
                templates.save(kind, args.length > 3 ? args[3] : args[2], values);
                audit.record(by.getName(), "custom.template", args[2], "saved as a template");
                Msg.ok(by, "Kept as a template. Use it with /" + command + " template " + (args.length > 3 ? args[3] : args[2]) + " <new name>.");
            } catch (IllegalArgumentException e) {
                Msg.err(by, "Not saved: " + e.getMessage() + ".");
            }
            return null;
        }
        Map<String, String> all = templates.list(kind);
        Map<String, Object> values = args.length > 1 ? templates.values(kind, args[1]) : null;
        if (values == null) {
            Msg.info(by, all.isEmpty() ? "There are no templates." : "Templates. /" + command + " template <template> <new name> makes one of your own:");
            all.forEach((id, about) -> Msg.info(by, "§f" + id + " §7" + about));
            return null;
        }
        String id = args.length > 2 ? args[2] : args[1];
        return change(by, id, true, "made from the template " + args[1], s -> {
            CustomFile.fill(s, values);
            s.set("about", null);
        });
    }

    /** A line that puts a command in the chat box when it is clicked, for the part that has to be typed. */
    static void hint(Player to, String text, String command) {
        to.sendMessage(Component.text("» " + text, NamedTextColor.AQUA).clickEvent(ClickEvent.suggestCommand(command))
                .hoverEvent(HoverEvent.showText(Component.text("Click, then finish the line: " + command))));
    }
}
