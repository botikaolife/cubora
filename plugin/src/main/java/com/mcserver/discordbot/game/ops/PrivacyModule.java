package com.mcserver.discordbot.game.ops;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.ops.OpsAlerts.Kind;
import com.mcserver.discordbot.game.ops.PersonalData.Person;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The {@code privacy} module: people see, copy or ask to delete what Minecord stores about them, staff decide, and old
 * records go after the time the owner chose. An approved deletion is carried out at the next start ({@link Erasures}).
 */
public final class PrivacyModule implements CommandExecutor, TabCompleter {

    public static final String PERMISSION = "minecord.privacy.admin";
    static final String FOLDER = "exports";
    private static final long DAY = 86_400;
    private static final long KEEP_FILES = 30 * DAY;

    /** Sends a file to someone on Discord; says whether it arrived. */
    public interface Courier {
        void send(String discordId, String fileName, String content, Consumer<Boolean> done);
    }

    /** A copy to hand over, or why there is none. */
    public record Copy(String problem, String fileName, String content, long request) { }

    private final Plugin plugin;
    private final Database db;
    private final SettingsService settings;
    private final PrivacyStore store;
    private final OpsAlerts alerts;
    private final AuditLog audit;
    private final PlayerDirectory directory;
    private volatile Courier courier;
    private BukkitTask timer;

    PrivacyModule(Plugin plugin, Database db, SettingsService settings, OpsAlerts alerts, AuditLog audit, PlayerDirectory directory) {
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        this.store = new PrivacyStore(db);
        this.alerts = alerts;
        this.audit = audit;
        this.directory = directory;
    }

    /** How a copy reaches someone on Discord; null while that is off. */
    public void courier(Courier c) {
        this.courier = c;
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    public void start() {
        // Not right away, so that a limit someone set by mistake can still be taken back.
        timer = Bukkit.getScheduler().runTaskTimer(plugin, () -> db.async(this::clean), 20 * 600, 20 * DAY);
    }

    public void stop() {
        if (timer != null) timer.cancel();
        timer = null;
    }

    private void clean() {
        long now = now();
        String gone = said(Retention.clean(db, settings::getInt, now));
        if (!gone.isEmpty()) {
            audit.write("minecord", "privacy.retention", "", gone, now);
            plugin.getLogger().info("Older than the limits of the privacy module and deleted: " + gone);
        }
        try (Stream<Path> files = Files.isDirectory(folder()) ? Files.list(folder()) : Stream.empty()) {
            for (Path f : files.toList()) if (Files.getLastModifiedTime(f).toInstant().getEpochSecond() < now - KEEP_FILES) Files.delete(f);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not tidy up " + folder() + ": " + e.getMessage());
        }
    }

    private static String said(Map<String, Integer> counts) {
        return counts.entrySet().stream().filter(e -> e.getValue() > 0).map(e -> e.getValue() + " " + e.getKey()).collect(Collectors.joining(", "));
    }

    private Path folder() {
        return plugin.getDataFolder().toPath().resolve(FOLDER);
    }

    // ---- what people do themselves, here and on Discord; database thread

    public Person person(UUID uuid, String name) {
        return new Person(uuid, name, store.discordOf(uuid));
    }

    /** What is stored, in one text without colours. */
    public String overview(Person p) {
        String what = said(PersonalData.count(db, p));
        PrivacyStore.Request r = store.latest("DELETE", p);
        String asked = r == null ? "" : switch (r.status()) {
            case "OPEN" -> " You asked to have it deleted; staff have not decided yet.";
            case "APPROVED" -> " It will be deleted when the server starts the next time.";
            case "DENIED" -> " Your last request to delete it was turned down" + (r.note().isEmpty() ? "." : ": " + r.note());
            default -> "";
        };
        return (what.isEmpty() ? "Nothing is stored about you." : "Stored about you: " + what + ".") + asked;
    }

    /** One copy a day, noted as a request. */
    public Copy copy(Person p) {
        if (!settings.getBoolean("privacy.export")) return new Copy("Copies are switched off. Ask the staff.", null, null, 0);
        PrivacyStore.Request last = store.latest("EXPORT", p);
        long now = now();
        if (last != null && last.at() > now - DAY) return new Copy("You can ask for a copy once a day. Try again in " + Durations.format(last.at() + DAY - now) + ".", null, null, 0);
        long id = store.add("EXPORT", p, "OPEN", "", now);
        return new Copy(null, "minecord-data-" + p.name().replaceAll("[^A-Za-z0-9_-]", "_") + "-" + id + ".json", PersonalData.export(db, p, now), id);
    }

    /** The copy reached the person. */
    public void delivered(long request) {
        store.move(request, "OPEN", "DONE", "minecord", "", now());
    }

    /** @return the answer for the person */
    public String askDeletion(Person p) {
        if (!settings.getBoolean("privacy.delete")) return "Asking for a deletion is switched off here. Talk to the staff.";
        PrivacyStore.Request r = store.latest("DELETE", p);
        if (r != null && (r.status().equals("OPEN") || r.status().equals("APPROVED"))) return "You asked for that already. /mydata cancel takes it back.";
        List<String> blockers = PersonalData.blockers(db, p);
        long id = store.add("DELETE", p, "OPEN", "", now());
        alerts.raise(Kind.PRIVACY, "delete " + id, p.name() + " asks to have their data deleted. /datarequests");
        return "Staff will look at your request (#" + id + "). Until your data is deleted, /mydata cancel takes it back."
                + (blockers.isEmpty() ? "" : " It can't be done while one of these is true: your account " + String.join("; ", blockers) + ".");
    }

    public String withdraw(Person p) {
        PrivacyStore.Request r = store.latest("DELETE", p);
        return r != null && store.move(r.id(), "OPEN APPROVED", "WITHDRAWN", p.name(), "", now()) ? "Your request is taken back. Nothing is deleted." : "There is no request to take back.";
    }

    // ---- commands

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("datarequests")) staff(sender, args);
        else if (sender instanceof Player p) own(p, args);
        else Msg.err(sender, "Only players have data here. For staff: /datarequests");
        return true;
    }

    private void own(Player p, String[] args) {
        UUID uuid = p.getUniqueId();
        String name = p.getName();
        switch (args.length == 0 ? "show" : args[0].toLowerCase(Locale.ROOT)) {
            case "show" -> say(p, () -> overview(person(uuid, name)), "/mydata export gives you a copy, /mydata delete asks to delete it.");
            case "export" -> db.async(() -> {
                String said;
                try {
                    said = export(person(uuid, name), uuid);
                } catch (RuntimeException | IOException e) {
                    plugin.getLogger().warning("Could not make a copy of someone's data: " + e.getMessage());
                    said = "That did not work. Ask the staff.";
                }
                tell(uuid, said);
            });
            case "delete" -> {
                if (args.length > 1 && args[1].equalsIgnoreCase("confirm")) say(p, () -> askDeletion(person(uuid, name)), null);
                else {
                    Msg.info(p, "This deletes your money, homes, ranks, statistics and everything else Minecord stores about you, and nobody can bring it back.");
                    Msg.info(p, "Punishments and reports stay, and payments stay without your name. Your inventory belongs to Minecraft and stays too.");
                    Msg.info(p, "To ask the staff for it: §f/mydata delete confirm");
                }
            }
            case "cancel" -> say(p, () -> withdraw(person(uuid, name)), null);
            default -> Msg.info(p, "/mydata [show | export | delete | cancel]");
        }
    }

    /** Database thread. */
    private String export(Person p, UUID player) throws IOException {
        Copy c = copy(p);
        if (c.problem() != null) return c.problem();
        Courier to = courier;
        if (to == null || p.discordId().isEmpty()) return handOver(p, c);
        to.send(p.discordId(), c.fileName(), c.content(), arrived -> db.async(() -> {
            if (arrived) delivered(c.request());
            String said;
            try {
                said = arrived ? "The bot sent you a private message on Discord with your data." : handOver(p, c);
            } catch (IOException e) {
                plugin.getLogger().warning("Could not write a copy of someone's data: " + e.getMessage());
                said = "That did not work. Ask the staff.";
            }
            tell(player, said);
        }));
        return "Your copy is on its way.";
    }

    /** Without Discord there is no private way to a player, so staff pass the file on. */
    private String handOver(Person p, Copy c) throws IOException {
        write(c.fileName(), c.content());
        alerts.raise(Kind.PRIVACY, "export " + c.request(), p.name() + " asked for a copy of their data. Pass on plugins/Minecord/" + FOLDER + "/" + c.fileName() + ", then /datarequests done " + c.request());
        return "Your copy is ready. A staff member has to pass the file on to you, because your Discord account is not linked or does not take messages.";
    }

    private void write(String name, String content) throws IOException {
        Files.createDirectories(folder());
        Path file = folder().resolve(name);
        Files.writeString(file, content);
        FileAccess.ownerOnly(file);
    }

    private void tell(UUID player, String text) {
        Tasks.sync(plugin, () -> {
            Player p = Bukkit.getPlayer(player);
            if (p != null) Msg.info(p, text);
        });
    }

    private void say(CommandSender to, java.util.function.Supplier<String> work, String more) {
        Tasks.db(plugin, db, work, said -> {
            Msg.info(to, said == null ? "That did not work. Ask the staff." : said);
            if (said != null && more != null) Msg.info(to, more);
        });
    }

    // ---- /datarequests

    private void staff(CommandSender sender, String[] args) {
        if (!sender.hasPermission(PERMISSION)) {
            Msg.err(sender, "You don't have permission.");
            return;
        }
        String sub = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
        String raw = args.length > 1 ? args[1].replace("#", "") : "";
        switch (sub) {
            case "list" -> Tasks.db(plugin, db, store::waiting, list -> {
                if (list == null) Msg.err(sender, "That did not work. See the console.");
                else if (list.isEmpty()) Msg.ok(sender, "No requests are waiting.");
                else for (PrivacyStore.Request r : list) {
                    Msg.raw(sender, "§f#" + r.id() + " §e" + r.name() + " §7" + (r.kind().equals("DELETE") ? "wants their data deleted" : "waits for the copy of their data") + ", " + Durations.format(Math.max(0, now() - r.at()))
                            + " ago" + (r.status().equals("APPROVED") ? " §a(approved, done at the next start)" : "") + (r.note().isEmpty() ? "" : " §7" + r.note()));
                }
                if (list != null && !list.isEmpty()) Msg.info(sender, "/datarequests approve | deny | done <number> [note]");
            });
            case "approve", "deny", "done" -> {
                if (raw.matches("\\d{1,15}")) say(sender, () -> decide(Long.parseLong(raw), sub, sender.getName(), Lookup.rest(args, 2)), null);
                else Msg.err(sender, "Which number? /datarequests shows them.");
            }
            case "export" -> {
                if (raw.isEmpty()) Msg.err(sender, "/datarequests export <player>");
                else Lookup.player(plugin, db, directory, sender, args[1], known -> say(sender, () -> {
                    String file = "minecord-data-" + known.name().replaceAll("[^A-Za-z0-9_-]", "_") + "-staff.json";
                    try {
                        write(file, PersonalData.export(db, person(known.uuid(), known.name()), now()));
                    } catch (IOException e) {
                        plugin.getLogger().warning("Could not write " + file + ": " + e.getMessage());
                        return "The file could not be written. See the console.";
                    }
                    audit.record(sender.getName(), "privacy.export", known.name(), "");
                    return "Written to plugins/Minecord/" + FOLDER + "/" + file + ". It is deleted after 30 days.";
                }, null));
            }
            case "retention" -> Tasks.db(plugin, db, () -> Retention.preview(db, settings::getInt, now()), old -> {
                if (old == null) Msg.err(sender, "That did not work. See the console.");
                else if (old.isEmpty()) Msg.info(sender, "Everything is kept. The limits are privacy.keep-... in /settings.");
                else Msg.info(sender, "The next daily clean-up deletes: " + (said(old).isEmpty() ? "nothing" : said(old)) + ".");
            });
            default -> Msg.info(sender, "/datarequests [list | approve <number> | deny <number> [reason] | done <number> | export <player> | retention]");
        }
    }

    /** Database thread. */
    String decide(long id, String what, String by, String note) {
        PrivacyStore.Request r = store.get(id);
        if (r == null) return "There is no request #" + id + ".";
        boolean deletion = r.kind().equals("DELETE");
        if (what.equals("done") == deletion && !what.equals("deny")) return deletion ? "Use approve or deny for a deletion." : "Pass the file on, then use done.";
        if (what.equals("approve")) {
            List<String> blockers = PersonalData.blockers(db, store.person(r));
            if (!blockers.isEmpty()) return "Not possible yet: " + r.name() + " " + String.join("; ", blockers) + ".";
        }
        String to = what.equals("approve") ? "APPROVED" : what.equals("deny") ? "DENIED" : "DONE";
        if (!store.move(id, what.equals("deny") ? "OPEN APPROVED" : "OPEN", to, by, note, now())) return "Request #" + id + " is not waiting any more.";
        // By number, or the audit trail would say for ever whose data was deleted.
        audit.record(by, "privacy." + what, "request #" + id, note);
        return switch (what) {
            case "approve" -> "Approved. The data of " + r.name() + " is deleted when the server starts the next time. Until then: /datarequests deny " + id;
            case "deny" -> "Request #" + id + " of " + r.name() + " is turned down.";
            default -> "Request #" + id + " is done.";
        };
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!command.getName().equalsIgnoreCase("datarequests")) return args.length == 1 ? Lookup.matching(List.of("show", "export", "delete", "cancel"), args) : List.of();
        if (!sender.hasPermission(PERMISSION)) return List.of();
        if (args.length == 1) return Lookup.matching(List.of("list", "approve", "deny", "done", "export", "retention"), args);
        return args.length == 2 && args[0].equalsIgnoreCase("export") ? Lookup.matching(Lookup.onlineNames(), args) : List.of();
    }
}
