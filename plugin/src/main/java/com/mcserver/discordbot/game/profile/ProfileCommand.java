package com.mcserver.discordbot.game.profile;

import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.util.Confirm;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.ProfileCodec;
import com.mcserver.discordbot.settings.ProfileService;
import com.mcserver.discordbot.settings.ProfileStore;
import com.mcserver.discordbot.settings.ServerProfile;
import com.mcserver.discordbot.settings.SettingException;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * {@code /profiles}: look at, preview, apply, undo and edit server profiles. Applying always takes two steps: the
 * preview lists every change, and confirming applies exactly that preview or nothing. Profiles hold module switches
 * and settings only, never permissions, ranks or player data.
 */
public final class ProfileCommand implements CommandExecutor, TabCompleter {

    public static final String PERMISSION = "minecord.profiles";
    private static final int LINES = 40;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneOffset.UTC);
    private static final List<String> SUBS = List.of("list", "show", "preview", "apply", "status", "undo", "clone", "save", "set", "unset",
            "compare", "versions", "revert", "export", "import", "delete", "help");

    private final ProfileService profiles;
    private final AuditLog audit;
    private final File folder;
    private final Logger log;
    private final Confirm confirm = new Confirm();
    /** The last preview each sender saw; confirming applies that one. */
    private final Map<String, ProfileService.Plan> previews = new HashMap<>();
    private final ProfileMenus menus;

    public ProfileCommand(ProfileService profiles, AuditLog audit, File dataFolder, Logger log) {
        this.profiles = profiles;
        this.audit = audit;
        this.folder = new File(dataFolder, "profiles");
        this.log = log;
        this.menus = new ProfileMenus(profiles, this);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERMISSION)) {
            Msg.err(sender, "You don't have permission.");
            return true;
        }
        try {
            if (args.length == 0 && sender instanceof Player player) menus.open(player);
            else run(sender, args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT), args);
        } catch (SettingException e) {
            Msg.err(sender, e.getMessage());
        } catch (IOException e) {
            log.log(Level.WARNING, "A profile file could not be read or written", e);
            Msg.err(sender, "That file could not be read or written (see the server log).");
        }
        return true;
    }

    private void run(CommandSender to, String sub, String[] args) throws IOException {
        int n = args.length;
        String a = n > 1 ? args[1] : "";
        String b = n > 2 ? args[2] : "";
        String actor = to.getName();
        switch (sub) {
            case "list" -> {
                for (ProfileService.Listing l : profiles.list()) {
                    Msg.raw(to, "§a" + l.profile().id() + " §f" + l.profile().name() + " §7- " + (l.builtIn() ? "built in" : "version " + l.revision() + " by " + l.by()));
                }
                Msg.raw(to, "§7/profiles preview <id> shows what a profile would change.");
            }
            case "show" -> {
                if (usage(to, n == 2, "show <id>")) return;
                ServerProfile p = profiles.get(a).profile();
                Msg.raw(to, "§a" + p.name() + "§7: " + p.description());
                List<String> lines = new ArrayList<>();
                p.values().forEach((k, v) -> lines.add("§7" + k + ": §f" + v));
                print(to, lines);
            }
            case "preview" -> {
                if (!usage(to, n == 2, "preview <id>")) preview(to, a);
            }
            case "apply" -> {
                if (usage(to, n == 2 || n == 3 && b.equalsIgnoreCase("confirm"), "apply <id> [confirm]")) return;
                if (n == 3) applySeen(to, a);
                else preview(to, a);
            }
            case "status" -> status(to);
            case "undo" -> undo(to);
            case "clone" -> {
                if (usage(to, n >= 3, "clone <id> <new id> [name]")) return;
                profiles.copy(a, b, Lookup.rest(args, 3), actor);
                Msg.ok(to, "Copied to " + b.toLowerCase(Locale.ROOT) + ". Change it with /profiles set " + b.toLowerCase(Locale.ROOT) + " <module or setting> <value>.");
            }
            case "save" -> {
                if (usage(to, n >= 2, "save <new id> [name]")) return;
                profiles.capture(a, Lookup.rest(args, 2), actor);
                Msg.ok(to, "Saved the server's switches and settings as " + a.toLowerCase(Locale.ROOT) + ".");
            }
            case "set" -> {
                if (usage(to, n >= 4, "set <id> <module or setting> <value>")) return;
                Msg.ok(to, "Saved as version " + profiles.edit(a, b, Lookup.rest(args, 3), actor) + ". The server itself has not changed.");
            }
            case "unset" -> {
                if (usage(to, n == 3, "unset <id> <module or setting>")) return;
                Msg.ok(to, "Saved as version " + profiles.edit(a, b, null, actor) + ". The profile now leaves " + b + " alone.");
            }
            case "compare" -> {
                if (usage(to, n == 2 || n == 3, "compare <id|current> [id|current]")) return;
                String other = n == 3 ? b : "current";
                List<String> lines = new ArrayList<>();
                for (ProfileService.Change c : profiles.compare(a, other)) lines.add("§f" + profiles.describe(c));
                if (lines.isEmpty()) Msg.info(to, "No differences.");
                else {
                    Msg.raw(to, "§a" + a + " §7-> §a" + other);
                    print(to, lines);
                }
            }
            case "versions" -> {
                if (usage(to, n == 2, "versions <id>")) return;
                List<String> lines = new ArrayList<>();
                for (ProfileStore.Revision r : profiles.versions(a)) lines.add("§f" + r.revision() + " §7" + time(r.at()) + " by " + r.actor());
                if (lines.isEmpty()) Msg.info(to, "Built-in profiles have no versions.");
                else print(to, lines);
            }
            case "revert" -> {
                int version = number(b);
                if (usage(to, n == 3 && version > 0, "revert <id> <version>")) return;
                Msg.ok(to, "Version " + version + " is back, as version " + profiles.revert(a, version, actor) + ". Apply it to change the server.");
            }
            case "export" -> {
                if (!usage(to, n == 2, "export <id>")) export(to, a);
            }
            case "import" -> {
                if (!usage(to, n == 2 || n == 3, "import <file name> [new id]")) load(to, a, n == 3 ? b : null);
            }
            case "delete" -> {
                if (usage(to, n == 2, "delete <id>")) return;
                ProfileService.Listing l = profiles.get(a);
                if (!l.builtIn() && !confirm.check(actor, "delete " + l.profile().id())) {
                    Msg.info(to, "This deletes the profile " + l.profile().id() + " and its " + l.revision() + " versions. The server's settings stay. Type it again within 30 seconds to confirm.");
                    return;
                }
                profiles.delete(a);
                audit.record(actor, "profile-delete", l.profile().id(), "");
                Msg.ok(to, "Deleted " + l.profile().id() + ".");
            }
            default -> Msg.info(to, "/profiles list | show, preview, apply, versions, export, delete <id> | status | undo | clone <id> <new id> | save <new id> | set <id> <module or setting> <value> | unset <id> <key> | compare <id> [id] | revert <id> <version> | import <file> [new id]");
        }
    }

    /** True (and says how) when the command was typed wrongly. */
    private static boolean usage(CommandSender to, boolean ok, String usage) {
        if (!ok) Msg.info(to, "Usage: /profiles " + usage);
        return !ok;
    }

    private static int number(String raw) {
        return raw.matches("\\d{1,8}") ? Integer.parseInt(raw) : -1;
    }

    static String time(long epochSeconds) {
        return TIME.format(Instant.ofEpochSecond(epochSeconds)) + " UTC";
    }

    private static void print(CommandSender to, List<String> lines) {
        int max = to instanceof Player ? LINES : lines.size();
        for (int i = 0; i < Math.min(max, lines.size()); i++) Msg.raw(to, lines.get(i));
        if (lines.size() > max) Msg.raw(to, "§7and " + (lines.size() - max) + " more; the console shows all of them.");
    }

    // ---- applying

    private void preview(CommandSender to, String id) {
        ProfileService.Plan plan = profiles.plan(id);
        Msg.raw(to, "§a" + plan.profile().name() + " §7would change " + plan.changes().size() + " values:");
        List<String> lines = new ArrayList<>();
        for (ProfileService.Change c : plan.changes()) lines.add("§f" + profiles.describe(c));
        print(to, lines);
        for (String s : plan.skipped()) Msg.raw(to, "§7Left out: " + s + ".");
        for (String p : plan.problems()) Msg.raw(to, "§c" + p);
        previews.remove(to.getName());
        if (!plan.problems().isEmpty()) Msg.err(to, "It cannot be applied until this is solved. Copy the profile and change it, or change the server first.");
        else if (plan.changes().isEmpty()) Msg.ok(to, "The server already matches this profile.");
        else {
            previews.put(to.getName(), plan);
            Msg.info(to, "Nothing has changed yet. Permissions, ranks and player data are never touched. Apply it with /profiles apply " + plan.profile().id() + " confirm.");
        }
    }

    private void applySeen(CommandSender to, String id) {
        ProfileService.Plan seen = previews.remove(to.getName());
        if (seen == null || !seen.profile().id().equalsIgnoreCase(id)) {
            preview(to, id);
            return;
        }
        apply(to, seen);
    }

    /** Applies a plan this sender was shown. */
    void apply(CommandSender to, ProfileService.Plan seen) {
        ProfileService.Outcome out = profiles.apply(seen, to.getName());
        audit.record(to.getName(), "profile-apply", seen.profile().id(), out.changed().size() + " changed, " + out.failed().size() + " failed");
        report(to, out, "Applied " + seen.profile().name() + ": " + out.changed().size() + " changes. /profiles undo puts them back.");
        for (ProfileService.Change c : seen.changes()) {
            if (!c.to().equals("true")) continue;
            if (c.key().equals("plots.enabled")) Msg.info(to, "Plots need a world, once: /plot admin createworld.");
            if (c.key().equals("islands.enabled")) Msg.info(to, "Islands need a world, once: /island admin createworld.");
            if (c.key().equals("mines.enabled")) Msg.info(to, "Mines are marked by hand: /mine help.");
        }
    }

    private static void report(CommandSender to, ProfileService.Outcome out, String done) {
        if (out.ok()) Msg.ok(to, done);
        else {
            Msg.err(to, out.changed().size() + " values changed and " + out.failed().size() + " did not:");
            for (String f : out.failed()) Msg.raw(to, "§c" + f);
        }
        if (!out.kept().isEmpty()) Msg.info(to, "Left alone because they were changed since: " + String.join(", ", out.kept()) + ".");
    }

    private void status(CommandSender to) {
        ProfileStore.Apply last = profiles.lastApply();
        if (last == null) {
            Msg.info(to, "No profile is applied, or the last one was undone.");
            return;
        }
        Msg.info(to, last.profile() + (last.revision() > 0 ? " version " + last.revision() : "") + " was applied " + time(last.at()) + " by " + last.actor() + ".");
        int left = profiles.undoPreview().size();
        Msg.raw(to, "§7/profiles undo would put back " + left + " values. /profiles preview " + last.profile() + " shows what has moved away from it.");
    }

    private void undo(CommandSender to) {
        List<ProfileService.Change> back = profiles.undoPreview();
        ProfileStore.Apply last = profiles.lastApply();
        if (!confirm.check(to.getName(), "undo " + last.id() + back)) {
            List<String> lines = new ArrayList<>();
            for (ProfileService.Change c : back) lines.add("§f" + profiles.describe(c));
            Msg.raw(to, "§7Undoing " + last.profile() + " would change:");
            print(to, lines);
            Msg.info(to, "Values changed since then stay as they are. Type it again within 30 seconds to confirm.");
            return;
        }
        ProfileService.Outcome out = profiles.undo(to.getName());
        audit.record(to.getName(), "profile-undo", last.profile(), out.changed().size() + " put back, " + out.failed().size() + " failed");
        report(to, out, "Undone: " + out.changed().size() + " values are back.");
    }

    // ---- files

    private void export(CommandSender to, String id) throws IOException {
        String text = profiles.export(id);
        String name = profiles.get(id).profile().id() + ".yml"; // a valid id is a safe file name
        Files.createDirectories(folder.toPath());
        Path file = folder.toPath().resolve(name);
        if (Files.exists(file) && !Files.readString(file).equals(text) && !confirm.check(to.getName(), "export " + name)) {
            Msg.info(to, "profiles/" + name + " exists and is different. Type it again within 30 seconds to replace it.");
            return;
        }
        Files.writeString(file, text);
        Msg.ok(to, "Written to plugins/Minecord/profiles/" + name + ".");
    }

    private void load(CommandSender to, String raw, String newId) throws IOException {
        String base = raw.toLowerCase(Locale.ROOT).endsWith(".yml") ? raw.substring(0, raw.length() - 4) : raw;
        if (!ServerProfile.validId(base)) throw new SettingException("Give the name of a file in plugins/Minecord/profiles, like my-server.yml (a-z, 0-9, _ and -).");
        Path file = folder.toPath().resolve(base + ".yml");
        if (!Files.isRegularFile(file)) throw new SettingException("There is no plugins/Minecord/profiles/" + base + ".yml.");
        if (Files.size(file) > ProfileCodec.MAX_CHARS) throw new SettingException("That file is too large to be a profile.");
        ProfileService.Imported in = profiles.importText(Files.readString(file), newId, to.getName());
        for (String s : in.skipped()) Msg.raw(to, "§7Left out: " + s);
        Msg.ok(to, "Imported. Nothing on the server changed; look at it with /profiles list and /profiles preview.");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(PERMISSION)) return List.of();
        List<String> out = new ArrayList<>();
        if (args.length == 1) out.addAll(SUBS);
        else {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (args.length == 2 && sub.equals("import")) {
                String[] files = folder.list((dir, name) -> name.endsWith(".yml"));
                if (files != null) out.addAll(List.of(files));
            } else if (args.length == 2 && !List.of("list", "status", "undo", "save", "help").contains(sub) || args.length == 3 && sub.equals("compare")) {
                for (ProfileService.Listing l : profiles.list()) out.add(l.profile().id());
                if (sub.equals("compare")) out.add("current");
            } else if (args.length == 3 && (sub.equals("set") || sub.equals("unset"))) {
                out.addAll(profiles.currentValues().keySet());
            } else if (args.length == 3 && sub.equals("apply")) out.add("confirm");
        }
        return Lookup.matching(out, args);
    }
}
