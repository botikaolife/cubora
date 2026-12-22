package com.mcserver.discordbot.game.custom;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.gameevent.EventRules;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** {@code /automation}: make, change, try out and follow rules, by typing or in a menu. For staff. */
public final class AutomationCommand implements CommandExecutor, TabCompleter {

    public static final String ADMIN = "minecord.automation.admin";
    private static final List<String> SUBS = List.of("list", "info", "create", "when", "if", "do", "set", "test", "run", "pause", "resume", "history", "template", "copy", "again",
            "delete", "reload", "help");
    private static final List<String> OPTIONS = List.of("cooldown", "once", "limit-per-hour", "retries", "retry-wait", "missed", "timezone");

    private final Plugin plugin;
    private final Database db;
    private final AutomationModule module;
    private final CustomFile<Rule> rules;
    private final Editing<Rule> editing;
    private final Templates templates;
    private final PlayerDirectory directory;
    private final AuditLog audit;

    public AutomationCommand(Plugin plugin, Database db, AutomationModule module, Templates templates, PlayerDirectory directory, AuditLog audit) {
        this.plugin = plugin;
        this.db = db;
        this.module = module;
        this.rules = module.rules();
        this.templates = templates;
        this.directory = directory;
        this.audit = audit;
        this.editing = new Editing<>(rules, templates, "rule", Rule::steps, audit, () -> { });
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            Msg.err(sender, "You don't have permission.");
            return true;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        String id = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        switch (sub) {
            case "" -> {
                if (sender instanceof Player p) MenuManager.open(p, listPage());
                else list(sender);
            }
            case "list" -> list(sender);
            case "help" -> help(sender, id);
            case "reload" -> {
                boolean read = module.reload();
                templates.reload();
                if (read) Msg.ok(sender, "Read automations.yml again: " + count(rules.all().size()) + (rules.problems().isEmpty() ? "." : ", and " + rules.problems().size() + " that can't be read (/automation list)."));
                else Msg.err(sender, "automations.yml could not be read. The rules from before stay in use; see the console.");
            }
            case "create" -> {
                if (args.length < 3) Msg.info(sender, "Usage: /automation create <name> <when>. For example: /automation create night daily 21:00. /automation help when lists what can start a rule.");
                else {
                    // Off until it is finished, so a half-made rule never runs.
                    Rule r = editing.change(sender, id, true, "created", s -> {
                        s.set("enabled", false);
                        s.set("when", Lookup.rest(args, 2));
                    });
                    if (r != null) made(sender, r);
                }
            }
            case "template" -> {
                Rule r = editing.template(sender, "automation", args);
                if (r != null) {
                    editing.change(sender, r.id(), false, "off until resumed", s -> s.set("enabled", false));
                    made(sender, r);
                }
            }
            case "history" -> history(sender, id);
            default -> {
                if (!SUBS.contains(sub)) {
                    help(sender, "");
                    return true;
                }
                if (sub.equals("delete")) {
                    if (editing.delete(sender, id)) module.forget(id);
                    return true;
                }
                Rule r = rules.get(id);
                if (r == null) {
                    String problem = rules.problems().get(id);
                    Msg.err(sender, id.isEmpty() ? "Name a rule: /automation " + sub + " <rule>" : problem != null ? "The rule " + id + " can't be read: " + problem + "." : "There is no rule called " + id + ".");
                    return true;
                }
                one(sender, sub, r, args);
            }
        }
        return true;
    }

    private static String count(int n) {
        return n + (n == 1 ? " rule" : " rules");
    }

    private void made(CommandSender to, Rule r) {
        Msg.ok(to, "Made the rule " + r.id() + ". It is off until you start it with /automation resume " + r.id() + ".");
        Msg.info(to, (r.steps().isEmpty() ? "Add what it does with /automation do " + r.id() + " add <step>, then try it" : "Try it") + " with /automation test " + r.id() + ".");
        if (to instanceof Player p) MenuManager.open(p, rulePage(r.id()));
    }

    private void one(CommandSender sender, String sub, Rule r, String[] args) {
        String id = r.id();
        String[] rest = args.length > 2 ? Arrays.copyOfRange(args, 2, args.length) : new String[0];
        switch (sub) {
            case "info" -> info(sender, r);
            case "when" -> {
                if (rest.length == 0) Msg.info(sender, "Usage: /automation when " + id + " <when>. /automation help when lists what can start a rule.");
                else if (editing.change(sender, id, false, "when " + String.join(" ", rest), s -> s.set("when", String.join(" ", rest))) != null) Msg.ok(sender, id + " now runs when: " + String.join(" ", rest) + ".");
            }
            case "if", "do" -> {
                Rule now = editing.change(sender, id, false, sub + " " + String.join(" ", rest), s -> Fields.edit(s, sub, rest));
                if (now != null) info(sender, now);
            }
            case "set" -> set(sender, id, rest);
            case "test" -> {
                Player p = who(sender, rest);
                for (String line : module.test(r, p)) Msg.info(sender, line);
                Msg.info(sender, "Nothing was done. /automation run " + id + " really does it.");
            }
            case "run" -> {
                if (!editing.may(sender, r)) {
                    Msg.err(sender, "It runs commands, and you need the permission " + Editing.COMMANDS + " for that.");
                    return;
                }
                String no = module.runNow(r, who(sender, rest), sender.getName());
                if (no != null) Msg.err(sender, "It did not run: " + no + ".");
                else {
                    audit.record(sender.getName(), "automation.run", id, String.join(" ", rest));
                    Msg.ok(sender, "Started " + id + ". /automation history " + id + " shows how it went.");
                }
            }
            case "pause", "resume" -> toggle(sender, r, sub.equals("resume"));
            case "copy" -> {
                if (rest.length != 1) Msg.info(sender, "Usage: /automation copy " + id + " <new name>");
                else {
                    Rule c = editing.copy(sender, id, rest[0].toLowerCase(Locale.ROOT));
                    if (c != null) {
                        editing.change(sender, c.id(), false, "off until resumed", s -> s.set("enabled", false));
                        made(sender, c);
                    }
                }
            }
            case "again" -> again(sender, id, rest);
            default -> help(sender, "");
        }
    }

    /** The player a rule is tried with: the one named, or whoever asks. */
    private static Player who(CommandSender sender, String[] rest) {
        return rest.length > 0 ? Bukkit.getPlayerExact(rest[0]) : sender instanceof Player p ? p : null;
    }

    private void toggle(CommandSender sender, Rule r, boolean on) {
        if (on) {
            if (!r.enabled() && editing.change(sender, r.id(), false, "switched on", s -> s.set("enabled", true)) == null) return;
            if (!editing.may(sender, r)) {
                Msg.err(sender, "It runs commands, and you need the permission " + Editing.COMMANDS + " for that.");
                return;
            }
            module.resume(r.id());
            audit.record(sender.getName(), "automation.resume", r.id(), "");
            Msg.ok(sender, r.id() + " is on." + (r.steps().isEmpty() ? " It has no steps yet, so it does nothing." : ""));
        } else {
            module.pause(r.id(), "paused by " + sender.getName());
            audit.record(sender.getName(), "automation.pause", r.id(), "");
            Msg.ok(sender, r.id() + " is paused. /automation resume " + r.id() + " starts it again.");
        }
    }

    private void set(CommandSender sender, String id, String[] rest) {
        String key = rest.length > 0 ? rest[0].toLowerCase(Locale.ROOT) : "";
        if (rest.length != 2 || !OPTIONS.contains(key)) {
            Msg.info(sender, "Usage: /automation set " + id + " <" + String.join("|", OPTIONS) + "> <value>, or default as the value.");
            return;
        }
        String v = rest[1];
        if (key.equals("once") && !v.equals("default") && !v.equals("yes") && !v.equals("no")) {
            Msg.err(sender, "Write yes or no.");
            return;
        }
        Object value = v.equals("default") ? null : key.equals("once") ? (Object) v.equals("yes") : v;
        if (editing.change(sender, id, false, key + " " + v, s -> s.set(key, value)) != null) Msg.ok(sender, id + ": " + key + " is now " + v + ".");
    }

    private void again(CommandSender sender, String id, String[] rest) {
        if (rest.length == 0) {
            Msg.info(sender, "Usage: /automation again " + id + " <player or everyone>: lets them have a once-only rule, or one with a cooldown, again.");
            return;
        }
        if (rest[0].equalsIgnoreCase("everyone")) {
            audit.record(sender.getName(), "automation.again", id, "everyone");
            module.again(id, null, n -> Msg.ok(sender, id + " can run again for " + n + (n == 1 ? " player." : " players.")));
            return;
        }
        Lookup.player(plugin, db, directory, sender, rest[0], known -> {
            audit.record(sender.getName(), "automation.again", id, known.name());
            module.again(id, known.uuid(), n -> Msg.ok(sender, n == 0 ? known.name() + " has not had it yet." : id + " can run again for " + known.name() + "."));
        });
    }

    // ---- showing

    private String status(Rule r) {
        String paused = module.paused(r);
        if (!paused.isEmpty()) return "§e" + paused;
        long next = module.nextAt(r);
        return "§aon" + (next > 0 ? "§7, next " + EventRules.show(next, module.zone(r)) + " (in " + Durations.format(next - AutomationModule.now()) + ")" : "");
    }

    private void list(CommandSender to) {
        if (rules.all().isEmpty() && rules.problems().isEmpty()) {
            Msg.info(to, "There are no rules yet. /automation template shows ready-made ones, /automation create <name> <when> starts your own.");
            return;
        }
        for (Rule r : rules.all().values()) Msg.info(to, "§f" + r.id() + " §7" + r.trigger().raw() + ": " + status(r));
        rules.problems().forEach((id, why) -> Msg.err(to, id + " can't be read: " + why));
    }

    private void info(CommandSender to, Rule r) {
        Msg.info(to, "§f" + r.id() + "§7: " + status(r));
        Msg.info(to, "When: §f" + r.trigger().raw());
        for (int i = 0; i < r.conditions().size(); i++) Msg.info(to, "If " + (i + 1) + ": §f" + r.conditions().get(i).raw());
        for (int i = 0; i < r.steps().size(); i++) Msg.info(to, "Do " + (i + 1) + ": §f" + r.steps().get(i).raw());
        if (r.steps().isEmpty()) Msg.info(to, "It has no steps yet: /automation do " + r.id() + " add <step>");
        List<String> limits = limits(r);
        if (!limits.isEmpty()) Msg.info(to, String.join(", ", limits) + ".");
        if (!module.skipped(r.id()).isEmpty()) Msg.info(to, "Last time it did not run: " + module.skipped(r.id()) + ".");
    }

    private static List<String> limits(Rule r) {
        List<String> out = new ArrayList<>();
        if (r.once()) out.add("Once per player");
        else if (r.cooldown() > 0) out.add("At most every " + Durations.format(r.cooldown()) + (r.trigger().kind().player ? " per player" : ""));
        if (r.perHour() > 0) out.add("at most " + r.perHour() + " times an hour");
        if (r.retries() > 0) out.add("tries again " + r.retries() + " times, every " + Durations.format(r.retryWait()));
        if (r.runMissed()) out.add("makes up for a missed time");
        if (r.zone() != null) out.add("time zone " + r.zone());
        return out;
    }

    private void history(CommandSender to, String rule) {
        Tasks.db(plugin, db, () -> module.store().history(rule.isEmpty() ? null : "rule:" + rule, 15), rows -> {
            if (rows == null || rows.isEmpty()) Msg.info(to, "Nothing has run yet.");
            else for (AutoStore.Run r : rows) Msg.info(to, line(r));
        });
    }

    private String line(AutoStore.Run r) {
        String colour = switch (r.result()) {
            case "DONE" -> "§a";
            case "FAILED" -> "§c";
            default -> "§e";
        };
        return EventRules.show(r.at(), module.zone(NO_ZONE)) + " §f" + r.source().substring(r.source().indexOf(':') + 1) + " " + colour + r.result().toLowerCase(Locale.ROOT) + "§7 "
                + r.detail() + " (" + r.cause() + (r.player().isEmpty() ? "" : ", " + r.player()) + ")";
    }

    private static final Rule NO_ZONE = new Rule("none", false, Trigger.parse("server-start"), List.of(), List.of(), 0, false, 0, 0, 0, false, null);

    private void help(CommandSender to, String about) {
        switch (about) {
            case "when" -> {
                for (Trigger.Kind k : Trigger.Kind.values()) if (k != Trigger.Kind.SCHEDULE) Msg.info(to, "§f" + k.id + " §7" + k.help + (k.values.isEmpty() ? "" : " §8{" + String.join("} {", k.values) + "}"));
                Msg.info(to, "§fA time§7: " + Schedule.HELP);
            }
            case "if" -> {
                for (Condition.Kind k : Condition.Kind.values()) Msg.info(to, "§f" + k.id() + " §7" + k.help);
                Msg.info(to, "Put §fnot§7 in front to turn one around.");
            }
            case "do" -> {
                for (Step.Kind k : Step.Kind.values()) Msg.info(to, "§f" + k.id() + " §7" + k.help);
                Msg.info(to, "Texts can use {player}, {world}, {level}, {balance}, {rank}, {playtime}, {online}, {max}, {time} and {date}, and colours like &a.");
            }
            default -> {
                Msg.info(to, "/automation opens the menu. /automation template <template> [name] makes a ready-made rule.");
                Msg.info(to, "/automation create <name> <when>, then if|do <name> add <line>, insert <n> <line>, remove <n> or move <n> <to>.");
                Msg.info(to, "/automation test|run <name> [player], pause|resume|info|delete <name>, history [name], copy <name> <new>, set <name> <option> <value>, again <name> <player>, reload.");
                Msg.info(to, "/automation help when, help if and help do list what you can write.");
            }
        }
    }

    // ---- the menu

    private MenuManager.Page listPage() {
        return MenuManager.paged("Automations", () -> {
            List<MenuManager.Entry> out = new ArrayList<>();
            for (Rule r : rules.all().values()) {
                List<String> lore = new ArrayList<>(List.of("§7When: §f" + r.trigger().raw(), "§7" + r.steps().size() + (r.steps().size() == 1 ? " step" : " steps"), status(r)));
                lore.add("§eClick to open");
                out.add(new MenuManager.Entry(Items.make(module.paused(r).isEmpty() ? Material.LIME_DYE : Material.GRAY_DYE, 1, "§f" + r.id(), lore), e -> {
                    if (ask(e.getWhoClicked()) instanceof Player p) MenuManager.push(p, rulePage(r.id()));
                }));
            }
            rules.problems().forEach((id, why) -> out.add(new MenuManager.Entry(Items.make(Material.BARRIER, 1, "§c" + id, wrap("§7Can't be read: " + why)), null)));
            out.add(new MenuManager.Entry(Items.make(Material.WRITABLE_BOOK, "§aNew rule", "§7From nothing: you type what starts it"), e -> {
                if (ask(e.getWhoClicked()) instanceof Player p) {
                    MenuManager.close(p);
                    Editing.hint(p, "Click here, then type a name and what starts the rule", "/automation create ");
                    Editing.hint(p, "See what can start a rule", "/automation help when");
                }
            }));
            out.add(new MenuManager.Entry(Items.make(Material.BOOKSHELF, "§aFrom a template", "§7Ready-made rules"), e -> {
                if (ask(e.getWhoClicked()) instanceof Player p) MenuManager.push(p, templatePage());
            }));
            return out;
        });
    }

    private MenuManager.Page templatePage() {
        return MenuManager.paged("Templates", () -> {
            List<MenuManager.Entry> out = new ArrayList<>();
            templates.list("rules").forEach((id, about) -> out.add(new MenuManager.Entry(Items.make(Material.PAPER, 1, "§f" + id, wrap("§7" + about)), e -> {
                if (!(ask(e.getWhoClicked()) instanceof Player p)) return;
                String name = id;
                for (int i = 2; rules.get(name) != null || rules.problems().containsKey(name); i++) name = id + "-" + i;
                onCommand(p, null, "automation", new String[] {"template", id, name});
            })));
            return out;
        });
    }

    /** The permission is asked again at every click. */
    private static Object ask(Object who) {
        return who instanceof Player p && p.hasPermission(ADMIN) ? p : null;
    }

    private static List<String> wrap(String text) {
        return com.mcserver.discordbot.game.gui.LoreWrap.wrap(text, 40);
    }

    private void button(MenuManager.Menu m, int slot, Material icon, String name, String about, java.util.function.Consumer<Player> click) {
        m.set(slot, Items.make(icon, 1, name, wrap("§7" + about)), e -> {
            if (ask(e.getWhoClicked()) instanceof Player p) click.accept(p);
        });
    }

    private void type(Player p, String text, String command) {
        MenuManager.close(p);
        Editing.hint(p, text, command);
    }

    private MenuManager.Page rulePage(String id) {
        return player -> {
            Rule r = rules.get(id);
            if (r == null) return null;
            MenuManager.Menu m = new MenuManager.Menu("Automation: " + id, 6);
            boolean on = module.paused(r).isEmpty();
            button(m, 0, on ? Material.LIME_DYE : Material.GRAY_DYE, on ? "§aOn" : "§eOff", on ? "Click to pause" : "It is " + module.paused(r) + ". Click to start it", p -> {
                toggle(p, r, !on);
                MenuManager.refresh(p);
            });
            button(m, 1, Material.CLOCK, "§fWhen: " + r.trigger().raw(), "Click to change it", p -> type(p, "Click here to change what starts " + id, "/automation when " + id + " " + r.trigger().raw()));
            button(m, 3, Material.SPYGLASS, "§fTest", "Shows what would happen for you, without doing it", p -> {
                MenuManager.close(p);
                p.performCommand("automation test " + id);
            });
            button(m, 4, Material.FIREWORK_ROCKET, "§fRun now", "Really does it, for you if it is about a player", p -> {
                MenuManager.close(p);
                p.performCommand("automation run " + id);
            });
            button(m, 5, Material.BOOK, "§fHistory", "The latest runs and what went wrong", p -> {
                MenuManager.close(p);
                p.performCommand("automation history " + id);
            });
            button(m, 7, Material.COMPARATOR, "§fLimits", limits(r).isEmpty() ? "None of its own. Click to set one" : String.join(", ", limits(r)) + ". Click to change", p ->
                    type(p, "Click here, then type one of " + String.join(", ", OPTIONS) + " and a value", "/automation set " + id + " "));
            button(m, 8, Material.LAVA_BUCKET, "§cDelete", "Asks once more", p -> {
                MenuManager.close(p);
                p.performCommand("automation delete " + id);
                Editing.hint(p, "Delete " + id, "/automation delete " + id);
            });
            lines(m, 9, 9, id, "if", r.conditions().stream().map(Condition::raw).toList(), Material.REPEATER, "Condition");
            lines(m, 18, 27, id, "do", r.steps().stream().map(Step::raw).toList(), Material.PAPER, "Step");
            return m;
        };
    }

    /** Shows lines from slot {@code from}; the last of {@code size} slots adds one. */
    private void lines(MenuManager.Menu m, int from, int size, String id, String key, List<String> lines, Material icon, String what) {
        for (int i = 0; i < lines.size() && i < size - 1; i++) {
            int n = i + 1;
            List<String> lore = new ArrayList<>(wrap("§f" + lines.get(i)));
            lore.add("§eLeft click to move it earlier");
            lore.add("§eShift + right click to remove it");
            m.set(from + i, Items.make(icon, n, "§b" + what + " " + n, lore), e -> {
                if (!(ask(e.getWhoClicked()) instanceof Player p)) return;
                Rule now = rules.get(id);
                List<String> current = now == null ? List.of() : key.equals("if") ? now.conditions().stream().map(Condition::raw).toList() : now.steps().stream().map(Step::raw).toList();
                if (current.equals(lines)) { // otherwise someone else changed it, and the number means another line now
                    String[] words = e.isShiftClick() && e.isRightClick() ? new String[] {"remove", "" + n} : e.isLeftClick() && n > 1 ? new String[] {"move", "" + n, "" + (n - 1)} : null;
                    if (words != null) editing.change(p, id, false, key + " " + String.join(" ", words), s -> Fields.edit(s, key, words));
                }
                MenuManager.refresh(p);
            });
        }
        button(m, from + size - 1, Material.LIME_STAINED_GLASS_PANE, "§aAdd a " + what.toLowerCase(Locale.ROOT), "Click, then type it in chat", p -> {
            type(p, "Click here, then type the " + what.toLowerCase(Locale.ROOT), "/automation " + key + " " + id + " add ");
            Editing.hint(p, "See what you can write", "/automation help " + key);
        });
    }

    // ---- typing

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(ADMIN)) return List.of();
        if (args.length == 1) return Lookup.matching(SUBS, args);
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            return switch (sub) {
                case "help" -> Lookup.matching(List.of("when", "if", "do"), args);
                case "template" -> Lookup.matching(with(templates.list("rules"), "save"), args);
                case "list", "reload", "create" -> List.of();
                case "delete" -> Lookup.matching(with(rules.problems(), rules.all().keySet().toArray(new String[0])), args);
                default -> Lookup.matching(rules.all().keySet(), args);
            };
        }
        boolean third = args.length == 3;
        return switch (sub) {
            case "create", "when" -> third ? Lookup.matching(whens(), args) : List.of();
            case "set" -> third ? Lookup.matching(OPTIONS, args) : args.length == 4 ? Lookup.matching(values(args[2]), args) : List.of();
            case "test", "run" -> third ? Lookup.matching(Lookup.onlineNames(), args) : List.of();
            case "again" -> {
                List<String> names = Lookup.onlineNames();
                names.add("everyone");
                yield third ? Lookup.matching(names, args) : List.of();
            }
            case "if", "do" -> third ? Lookup.matching(List.of("add", "insert", "remove", "move"), args)
                    : args.length == 4 && args[2].equals("add") || args.length == 5 && args[2].equals("insert") ? Lookup.matching(sub.equals("if") ? ifs() : dos(), args) : List.of();
            default -> List.of();
        };
    }

    private static List<String> with(Map<String, String> map, String... more) {
        List<String> out = new ArrayList<>(map.keySet());
        out.addAll(List.of(more));
        return out;
    }

    private static List<String> values(String option) {
        return switch (option) {
            case "once" -> List.of("yes", "no", "default");
            case "missed" -> List.of("skip", "run");
            case "limit-per-hour", "retries" -> List.of("0", "3", "default");
            case "timezone" -> List.of("Europe/London", "America/New_York", "default");
            default -> List.of("30s", "10m", "1h", "1d", "default");
        };
    }

    private static List<String> whens() {
        List<String> out = new ArrayList<>(List.of("every", "daily", "weekly", "monthly", "once"));
        for (Trigger.Kind k : Trigger.Kind.values()) if (k != Trigger.Kind.SCHEDULE) out.add(k.id);
        return out;
    }

    static List<String> ifs() {
        List<String> out = new ArrayList<>(List.of("not"));
        for (Condition.Kind k : Condition.Kind.values()) out.add(k.id());
        return out;
    }

    static List<String> dos() {
        return Arrays.stream(Step.Kind.values()).map(Step.Kind::id).toList();
    }
}
