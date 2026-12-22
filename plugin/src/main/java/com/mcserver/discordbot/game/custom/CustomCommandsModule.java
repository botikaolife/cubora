package com.mcserver.discordbot.game.custom;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The {@code customcommands} module: commands and aliases from {@code custom/commands.yml}, real server commands while
 * the module runs. {@code /customcommand} makes and changes them. Main thread.
 */
public final class CustomCommandsModule implements CommandExecutor, TabCompleter {

    static final String ID = "customcommands";
    public static final String ADMIN = "minecord.customcommands.admin";
    private static final List<String> SUBS = List.of("list", "info", "create", "alias", "do", "if", "set", "aliases", "template", "copy", "delete", "reload", "help");
    private static final List<String> OPTIONS = List.of("description", "usage", "permission", "args", "cooldown", "once", "discord");

    private final Plugin plugin;
    private final Database db;
    private final CustomFile<CustomCommand> file;
    private final AutoStore store;
    private final PlayerScripts scripts;
    private final Templates templates;
    private final Editing<CustomCommand> editing;
    private final CommandRegistrar registrar;
    /** Names that could not be used, because another command has them. */
    private final Map<String, String> taken = new LinkedHashMap<>();
    /** Answers for Discord by name; replaced as a whole, so any thread can read it. */
    private volatile Map<String, String> answers = Map.of();
    private boolean on;

    public CustomCommandsModule(Plugin plugin, Database db, CustomFile<CustomCommand> file, AutoStore store, ScriptRunner runner, Templates templates, AuditLog audit) {
        this.plugin = plugin;
        this.db = db;
        this.file = file;
        this.store = store;
        this.scripts = new PlayerScripts(plugin, db, store, runner);
        this.templates = templates;
        this.editing = new Editing<>(file, templates, "command", CustomCommand::steps, audit, this::register);
        this.registrar = new CommandRegistrar(plugin);
    }

    public void start() {
        on = true;
        file.reload();
        register();
    }

    public void stop() {
        on = false;
        scripts.runner.stop(ID, null, "the server or the module was stopped");
        registrar.replace(List.of());
        answers = Map.of();
    }

    public boolean reload() {
        boolean read = file.reload();
        register();
        return read;
    }

    /** The Discord answer with this name or alias, with its values filled in; null when there is none. Any thread. */
    public String answer(String name) {
        return answers.get(name.toLowerCase(Locale.ROOT));
    }

    /** Placeholders for {@link #answer}. Main thread. */
    public Map<String, String> general() {
        return scripts.runner.general();
    }

    private void register() {
        if (!on) return;
        List<Command> commands = new ArrayList<>();
        Map<String, String> discord = new HashMap<>();
        Map<String, String> names = new HashMap<>();
        taken.clear();
        for (CustomCommand c : file.all().values()) {
            List<String> labels = new ArrayList<>(List.of(c.id()));
            labels.addAll(c.aliases());
            List<String> free = new ArrayList<>();
            for (String l : labels) {
                String other = names.get(l);
                if (other != null) taken.put(l, "/" + other + " uses it");
                else if (!c.steps().isEmpty() && registrar.taken(l)) taken.put(l, "another command has this name");
                else {
                    names.put(l, c.id());
                    free.add(l);
                    if (!c.discord().isEmpty()) discord.put(l, c.discord());
                }
            }
            if (free.contains(c.id()) && !c.steps().isEmpty()) commands.add(new Live(c, free.subList(1, free.size())));
        }
        taken.forEach((label, why) -> plugin.getLogger().warning("Custom command /" + label + " can't be used: " + why + "."));
        registrar.replace(commands);
        answers = Map.copyOf(discord);
    }

    /** One custom command as the server knows it. */
    private final class Live extends Command {
        private final CustomCommand def;

        Live(CustomCommand def, List<String> aliases) {
            super(def.id(), def.description().isEmpty() ? "A command of this server" : def.description(), "/" + def.id() + " " + def.usage(), aliases);
            this.def = def;
            if (!def.permission().isEmpty()) setPermission(def.permission());
        }

        @Override
        public boolean execute(CommandSender sender, String label, String[] args) {
            if (!on || !(sender instanceof Player p)) {
                Msg.err(sender, on ? "Only players can use this command." : "That command is switched off.");
                return true;
            }
            if (!def.permission().isEmpty() && !p.hasPermission(def.permission()) || !scripts.fits(p, def.conditions())) {
                Msg.err(p, "You can't use that right now.");
                return true;
            }
            if (args.length < def.minArgs()) {
                Msg.info(p, "Usage: /" + def.id() + (def.usage().isEmpty() ? " <" + def.minArgs() + (def.minArgs() == 1 ? " word>" : " words>") : " " + def.usage()));
                return true;
            }
            Map<String, String> v = new HashMap<>();
            v.put("args", String.join(" ", args));
            for (int i = 1; i <= 9; i++) v.put("arg" + i, args.length >= i ? args[i - 1] : "");
            scripts.run(ID, "command:" + def.id(), "/" + def.id(), p, def.steps(), def.cooldown(), def.once(), v);
            return true;
        }

        @Override
        public List<String> tabComplete(CommandSender sender, String alias, String[] args) {
            return sender instanceof Player p && args.length > 0 ? Lookup.matching(Lookup.visibleTo(p), args) : List.of();
        }
    }

    // ---- /customcommand

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            Msg.err(sender, "You don't have permission.");
            return true;
        }
        String sub = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
        String id = args.length > 1 ? args[1].toLowerCase(Locale.ROOT).replaceFirst("^/", "") : "";
        String[] rest = args.length > 2 ? Arrays.copyOfRange(args, 2, args.length) : new String[0];
        String text = String.join(" ", rest);
        switch (sub) {
            case "list" -> list(sender);
            case "reload" -> {
                templates.reload();
                if (reload()) Msg.ok(sender, "Read commands.yml again.");
                else Msg.err(sender, "commands.yml could not be read. The commands from before stay in use; see the console.");
            }
            case "create" -> {
                if (text.isEmpty()) Msg.info(sender, "Usage: /customcommand create <name> <answer>. For example: /customcommand create rules &eBe kind and have fun!");
                else if (free(sender, id)) made(sender, editing.change(sender, id, true, "created", s -> s.set("do", List.of("message " + text))));
            }
            case "alias" -> {
                if (text.isEmpty()) Msg.info(sender, "Usage: /customcommand alias <new name> <command>. For example: /customcommand alias hub warp hub");
                else if (free(sender, id)) made(sender, editing.change(sender, id, true, "short for /" + text, s -> s.set("do", List.of("command " + text.replaceFirst("^/", "") + (text.contains("{") ? "" : " {args}")))));
            }
            case "template" -> {
                String name = args.length > 2 ? args[2] : args.length > 1 ? args[1] : "";
                if (args.length < 2 || args[1].equalsIgnoreCase("save") || templates.list("commands").get(args[1]) == null || free(sender, name)) made(sender, editing.template(sender, "customcommand", args));
            }
            case "copy" -> {
                if (rest.length != 1) Msg.info(sender, "Usage: /customcommand copy <name> <new name>");
                else if (free(sender, rest[0])) made(sender, editing.copy(sender, id, rest[0].toLowerCase(Locale.ROOT)));
            }
            case "delete" -> {
                if (editing.delete(sender, id)) db.async(() -> store.forget("command:" + id));
            }
            case "info", "do", "if", "set", "aliases" -> {
                if (file.get(id) == null) {
                    String problem = file.problems().get(id);
                    Msg.err(sender, problem != null ? id + " can't be read: " + problem + "." : "There is no custom command called " + (id.isEmpty() ? "that" : id) + ". /customcommand list shows them.");
                    return true;
                }
                switch (sub) {
                    case "do", "if" -> show(sender, editing.change(sender, id, false, sub + " " + text, s -> Fields.edit(s, sub, rest)));
                    case "aliases" -> show(sender, editing.change(sender, id, false, "aliases " + text, s -> s.set("aliases",
                            text.isEmpty() ? null : Arrays.stream(text.toLowerCase(Locale.ROOT).split("[,\\s]+")).toList())));
                    case "set" -> set(sender, id, rest);
                    default -> show(sender, file.get(id));
                }
            }
            default -> {
                Msg.info(sender, "/customcommand create <name> <answer>, or alias <new name> <command> for a short name.");
                Msg.info(sender, "/customcommand do|if <name> add <line>, insert <n> <line>, remove <n> or move <n> <to>. /automation help do lists the steps; {arg1} to {arg9} and {args} are what the player typed.");
                Msg.info(sender, "/customcommand set <name> <" + String.join("|", OPTIONS) + "> <value or default>, aliases <name> <names>, info|delete <name>, copy <name> <new>, template, reload.");
            }
        }
        return true;
    }

    private boolean free(CommandSender to, String name) {
        if (!registrar.taken(name.toLowerCase(Locale.ROOT))) return true;
        Msg.err(to, "/" + name + " is already a command of the server.");
        return false;
    }

    private void made(CommandSender to, CustomCommand c) {
        if (c == null) return;
        Msg.ok(to, "Made /" + c.id() + ". Players can use it now.");
        show(to, c);
    }

    private void list(CommandSender to) {
        if (file.all().isEmpty() && file.problems().isEmpty()) {
            Msg.info(to, "There are no custom commands yet. Make one: /customcommand create rules &eBe kind and have fun!");
            return;
        }
        for (CustomCommand c : file.all().values()) {
            Msg.info(to, "§f/" + c.id() + " §7" + (c.description().isEmpty() ? c.steps().isEmpty() ? "only on Discord" : c.steps().get(0).raw() : c.description())
                    + (taken.containsKey(c.id()) ? " §c(not in use: " + taken.get(c.id()) + ")" : ""));
        }
        file.problems().forEach((id, why) -> Msg.err(to, id + " can't be read: " + why));
    }

    private void show(CommandSender to, CustomCommand c) {
        if (c == null) return;
        Msg.info(to, "§f/" + c.id() + (c.aliases().isEmpty() ? "" : " §7also /" + String.join(", /", c.aliases())) + (c.permission().isEmpty() ? " §7for everyone" : " §7needs " + c.permission()));
        for (int i = 0; i < c.conditions().size(); i++) Msg.info(to, "If " + (i + 1) + ": §f" + c.conditions().get(i).raw());
        for (int i = 0; i < c.steps().size(); i++) Msg.info(to, "Do " + (i + 1) + ": §f" + c.steps().get(i).raw());
        if (!c.discord().isEmpty()) Msg.info(to, "On Discord: §f" + c.discord());
        if (c.once()) Msg.info(to, "Once per player.");
        else if (c.cooldown() > 0) Msg.info(to, "Every " + com.mcserver.discordbot.game.util.Durations.format(c.cooldown()) + " per player.");
        String warning = c.permission().isEmpty() ? PlayerScripts.warning(c.steps(), c.cooldown(), c.once()) : null;
        if (warning != null) Msg.info(to, warning);
        for (String l : c.aliases()) if (taken.containsKey(l)) Msg.err(to, "/" + l + " is not in use: " + taken.get(l) + ".");
    }

    private void set(CommandSender to, String id, String[] rest) {
        String key = rest.length > 0 ? rest[0].toLowerCase(Locale.ROOT) : "";
        String v = Lookup.rest(rest, 1);
        if (!OPTIONS.contains(key) || v.isEmpty()) {
            Msg.info(to, "Usage: /customcommand set " + id + " <" + String.join("|", OPTIONS) + "> <value>, or default as the value.");
            return;
        }
        if (key.equals("once") && !List.of("yes", "no", "default").contains(v)) {
            Msg.err(to, "Write yes or no.");
            return;
        }
        Object value = v.equals("default") ? null : key.equals("once") ? (Object) v.equals("yes") : v;
        show(to, editing.change(to, id, false, key + " " + v, s -> s.set(key, value)));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(ADMIN)) return List.of();
        if (args.length == 1) return Lookup.matching(SUBS, args);
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            return switch (sub) {
                case "template" -> Lookup.matching(templates.list("commands").keySet(), args);
                case "list", "reload", "create", "alias", "help" -> List.of();
                default -> Lookup.matching(file.all().keySet(), args);
            };
        }
        if (sub.equals("set")) return args.length == 3 ? Lookup.matching(OPTIONS, args) : args[2].equals("once") ? Lookup.matching(List.of("yes", "no"), args) : List.of();
        if (sub.equals("do") || sub.equals("if")) {
            if (args.length == 3) return Lookup.matching(List.of("add", "insert", "remove", "move"), args);
            if (args.length == 4 && args[2].equals("add") || args.length == 5 && args[2].equals("insert")) return Lookup.matching(sub.equals("if") ? AutomationCommand.ifs() : AutomationCommand.dos(), args);
        }
        return List.of();
    }
}
