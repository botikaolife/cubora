package com.mcserver.discordbot.game.custom;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.plugin.Plugin;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** The {@code bundles} module: {@code /bundle} makes named sets of rewards and gives them, also to players who are offline. For staff. */
public final class BundlesCommand implements CommandExecutor, TabCompleter {

    public static final String ADMIN = "minecord.bundles.admin";
    private static final List<String> SUBS = List.of("list", "create", "add", "remove", "name", "give", "template", "copy", "delete", "reload");

    private final Plugin plugin;
    private final Database db;
    private final CustomFile<Bundle> file;
    private final ScriptRunner runner;
    private final Editing<Bundle> editing;
    private final PlayerDirectory directory;
    private final AuditLog audit;

    public BundlesCommand(Plugin plugin, Database db, CustomFile<Bundle> file, ScriptRunner runner, Templates templates, PlayerDirectory directory, AuditLog audit) {
        this.plugin = plugin;
        this.db = db;
        this.file = file;
        this.runner = runner;
        this.directory = directory;
        this.audit = audit;
        this.editing = new Editing<>(file, templates, "bundle", b -> List.of(), audit, () -> { });
    }

    public void start() {
        file.reload();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            Msg.err(sender, "You don't have permission.");
            return true;
        }
        String sub = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
        String id = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        String text = Lookup.rest(args, 2);
        switch (sub) {
            case "list" -> {
                if (file.all().isEmpty()) Msg.info(sender, "There are no bundles yet. Make one: /bundle create starter MONEY 100");
                for (Bundle b : file.all().values()) Msg.info(sender, "§f" + b.id() + " §7" + runner.describe(b));
                file.problems().forEach((bad, why) -> Msg.err(sender, bad + " can't be read: " + why));
            }
            case "reload" -> {
                if (file.reload()) Msg.ok(sender, "Read bundles.yml again.");
                else Msg.err(sender, "bundles.yml could not be read. The bundles from before stay in use; see the console.");
            }
            case "create", "add" -> {
                if (text.isEmpty()) Msg.info(sender, "Usage: /bundle " + sub + " <name> <reward>, where a reward is MONEY 100, ITEM DIAMOND 3, KEY common 1 or XP 50.");
                else shown(sender, editing.change(sender, id, sub.equals("create"), "add " + text, s -> Fields.edit(s, "rewards", ("add " + text).split(" "))));
            }
            case "remove" -> shown(sender, editing.change(sender, id, false, "remove " + text, s -> Fields.edit(s, "rewards", ("remove " + text).split(" "))));
            case "name" -> {
                if (text.isEmpty()) Msg.info(sender, "Usage: /bundle name <bundle> <what players see>");
                else shown(sender, editing.change(sender, id, false, "name " + text, s -> s.set("name", text)));
            }
            case "template" -> shown(sender, editing.template(sender, "bundle", args));
            case "copy" -> shown(sender, editing.copy(sender, id, text.toLowerCase(Locale.ROOT)));
            case "delete" -> editing.delete(sender, id);
            case "give" -> give(sender, file.get(id), text);
            default -> Msg.info(sender, "/bundle list | create <name> <reward> | add <name> <reward> | remove <name> <n> | name <name> <text> | give <name> <player> | template | copy <name> <new> | delete <name> | reload");
        }
        return true;
    }

    private void shown(CommandSender to, Bundle b) {
        if (b != null) Msg.ok(to, b.id() + ": §7" + runner.describe(b));
    }

    private void give(CommandSender sender, Bundle b, String player) {
        if (b == null || player.isEmpty()) {
            Msg.info(sender, "Usage: /bundle give <name> <player>. /bundle list shows the names.");
            return;
        }
        if (b.rewards().isEmpty()) {
            Msg.err(sender, "That bundle is empty.");
            return;
        }
        Lookup.player(plugin, db, directory, sender, player, known -> {
            audit.record(sender.getName(), "bundle.give", known.name(), b.id());
            runner.pay(List.of(new ScriptRunner.Target(known.uuid(), known.name())), b.rewards(), "bundle:" + b.id() + ":" + System.nanoTime(), "staff",
                    Template.colours(b.name()), error -> {
                        if (error == null) Msg.ok(sender, "Gave " + b.id() + " to " + known.name() + ".");
                        else Msg.err(sender, "Not given: " + error + ".");
                    });
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(ADMIN)) return List.of();
        if (args.length == 1) return Lookup.matching(SUBS, args);
        if (args.length == 2 && !args[0].equalsIgnoreCase("create")) return Lookup.matching(file.all().keySet(), args);
        if (args.length == 3 && args[0].equalsIgnoreCase("give")) return Lookup.matching(Lookup.onlineNames(), args);
        if (args.length == 3 && List.of("create", "add").contains(args[0].toLowerCase(Locale.ROOT))) return Lookup.matching(Arrays.asList("MONEY", "ITEM", "KEY", "XP"), args);
        return List.of();
    }
}
