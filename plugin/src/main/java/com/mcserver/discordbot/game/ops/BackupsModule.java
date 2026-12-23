package com.mcserver.discordbot.game.ops;

import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.ops.BackupFiles.BackupException;
import com.mcserver.discordbot.game.ops.BackupFiles.Info;
import com.mcserver.discordbot.game.ops.BackupFiles.WorldFolder;
import com.mcserver.discordbot.game.ops.OpsAlerts.Kind;
import com.mcserver.discordbot.game.util.Confirm;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * The {@code backups} module: {@code /backup} makes, checks, deletes and puts back copies, one at a time on a thread of
 * its own. Restoring replaces Minecord's data at the next start, after someone confirmed it; worlds are only unpacked.
 */
public final class BackupsModule implements CommandExecutor, TabCompleter {

    public static final String PERMISSION = "minecord.backups";
    /** Deleting a backup, and putting one back. */
    public static final String RESTORE = "minecord.backups.restore";
    private static final long GB = 1024L * 1024 * 1024;
    private static final long RETRY_SECONDS = 3600;
    private static final long SETTLE_MILLIS = 5000;

    /** What is on disk, as of the last look. */
    private volatile List<Info> known = List.of();
    private volatile String working;
    private volatile boolean stopping;
    private final Plugin plugin;
    private final SettingsService settings;
    private final GameConfig config;
    private final int schema;
    private final AuditLog audit;
    private final OpsAlerts alerts;
    private final Confirm confirm = new Confirm();
    private final Map<World, Boolean> autosave = new HashMap<>();
    private BackupFiles files;
    private ExecutorService worker;
    private BukkitTask timer;
    private long failedAt;

    BackupsModule(Plugin plugin, SettingsService settings, GameConfig config, int schema, AuditLog audit, OpsAlerts alerts) {
        this.plugin = plugin;
        this.settings = settings;
        this.config = config;
        this.schema = schema;
        this.audit = audit;
        this.alerts = alerts;
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    public void start() {
        stopping = false;
        working = null;
        failedAt = 0;
        Path data = plugin.getDataFolder().toPath();
        String folder = config.string("backups.folder", "").strip();
        files = new BackupFiles(data, folder.isEmpty() ? data.resolve("backups") : Path.of(folder).toAbsolutePath());
        worker = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "Minecord-Backup");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });
        BackupFiles f = files;
        worker.execute(() -> known = f.list());
        // The first look comes after a while, so a restart does not begin with a backup.
        timer = Bukkit.getScheduler().runTaskTimer(plugin, this::minute, 20 * 300, 20 * 60);
    }

    public void stop() {
        stopping = true;
        if (timer != null) timer.cancel();
        timer = null;
        if (worker != null) {
            worker.shutdown();
            try {
                worker.awaitTermination(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        saveAgain();
        confirm.clear();
    }

    private void minute() {
        long every = settings.getInt("backups.every-hours") * 3600;
        long now = now();
        if (every <= 0 || working != null || now - failedAt < RETRY_SECONDS) return;
        long last = known.stream().filter(Info::automatic).mapToLong(Info::at).max().orElse(0);
        if (now - last >= every) make(BackupFiles.AUTO, "minecord", "", settings.getBoolean("backups.worlds"), said -> { });
    }

    public List<Info> known() {
        return known;
    }

    // ---- making

    /** Starts a backup. {@code done} gets a sentence, on the main thread. Main thread only. */
    public void make(String kind, String by, String note, boolean worlds, Consumer<String> done) {
        if (working != null) {
            done.accept("Not now: " + working + ".");
            return;
        }
        working = "a backup is being made";
        List<WorldFolder> folders = worlds ? folders() : List.of();
        if (worlds) {
            for (World w : Bukkit.getWorlds()) {
                autosave.put(w, w.isAutoSave());
                w.setAutoSave(false);
            }
            // Waits until everything is on disk, unlike World.save().
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "minecraft:save-all flush");
        }
        long minFree = settings.getInt("backups.min-free-gb") * GB;
        int keep = (int) settings.getInt("backups.keep");
        long began = now();
        BackupFiles f = files;
        worker.execute(() -> {
            String said;
            boolean good = false;
            try {
                // Newer servers finish writing level.dat and player files on another thread after the save.
                if (worlds) Thread.sleep(SETTLE_MILLIS);
                Info i = f.create(kind, by, note, plugin.getDescription().getVersion(), folders, minFree, began, () -> stopping);
                good = true;
                said = "Backup " + i.id() + " is ready and checked: " + size(i.bytes()) + ", took " + Durations.format(now() - began) + "."
                        + (i.moved() > 0 ? " " + i.moved() + " world files changed while they were copied. For a perfect copy of a world, stop the server and copy its folder." : "");
                audit.record(by, "backup.create", i.id(), kind + (i.worlds() ? " with worlds" : "") + (note.isEmpty() ? "" : ": " + note));
                plugin.getLogger().info(said);
                if (kind.equals(BackupFiles.AUTO)) for (String gone : f.prune(keep)) plugin.getLogger().info("Removed the old automatic backup " + gone + " (backups.keep is " + keep + ").");
            } catch (IOException | BackupException | InterruptedException | RuntimeException e) {
                said = "The backup failed: " + e.getMessage() + ".";
                if (!good && !stopping) alerts.raise(Kind.BACKUP, "failed", said, 6 * 3600);
            }
            known = f.list();
            String text = said;
            boolean ok = good;
            Tasks.sync(plugin, () -> {
                if (!ok) failedAt = now();
                saveAgain();
                working = null;
                done.accept(text);
            });
        });
    }

    private void saveAgain() {
        autosave.forEach(World::setAutoSave);
        autosave.clear();
    }

    /** The folders of all worlds; a world that lives inside another one's folder comes with that one. */
    private static List<WorldFolder> folders() {
        Path container = Bukkit.getWorldContainer().toPath().toAbsolutePath().normalize();
        List<Path> all = new ArrayList<>();
        for (World w : Bukkit.getWorlds()) all.add(w.getWorldFolder().toPath().toAbsolutePath().normalize());
        // Paper 26.1 and newer keep each world inside the main one, whose own folder also holds the players.
        Path main = container.resolve(Bukkit.getWorlds().get(0).getName());
        if (java.nio.file.Files.isDirectory(main)) all.add(main);
        List<WorldFolder> out = new ArrayList<>();
        for (Path p : all.stream().distinct().sorted().toList()) {
            if (out.stream().anyMatch(w -> p.startsWith(w.path()))) continue;
            String name = p.startsWith(container) && !p.equals(container) ? container.relativize(p).toString().replace('\\', '/') : p.getFileName().toString();
            out.add(new WorldFolder(name, p));
        }
        return out;
    }

    static String size(long bytes) {
        return bytes < 1024 * 1024 ? Math.max(1, bytes / 1024) + " KB" : bytes < GB ? bytes / (1024 * 1024) + " MB" : Trend.number((double) bytes / GB) + " GB";
    }

    // ---- /backup

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERMISSION)) {
            Msg.err(sender, "You don't have permission.");
            return true;
        }
        String sub = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
        String id = args.length > 1 ? args[1] : "";
        if (List.of("delete", "restore", "cancel").contains(sub) && !sender.hasPermission(RESTORE)) {
            Msg.err(sender, "You need the permission " + RESTORE + " for that.");
            return true;
        }
        if (List.of("info", "verify", "delete", "restore", "unpack").contains(sub) && find(id) == null) {
            Msg.err(sender, "Which backup? /backup list shows their names.");
            return true;
        }
        switch (sub) {
            case "list" -> list(sender);
            case "create", "worlds" -> {
                Msg.info(sender, "Making a backup" + (sub.equals("worlds") ? " with the worlds. The server may stutter while everything is saved" : "") + "...");
                make(BackupFiles.MANUAL, sender.getName(), Lookup.rest(args, 1), sub.equals("worlds"), said -> Msg.info(sender, said));
            }
            case "info" -> info(sender, find(id));
            case "verify" -> job(sender, "a backup is being checked", () -> {
                String problem = files.verify(id);
                if (problem != null) alerts.raise(Kind.BACKUP, id, "Backup " + id + " is not good: " + problem + ".");
                return problem == null ? "Backup " + id + " is complete and undamaged." : "Don't rely on backup " + id + ": " + problem + ".";
            });
            case "delete" -> {
                if (!confirm.check(sender.getName(), "delete " + id)) {
                    Msg.info(sender, "This deletes backup " + id + " for good. Type the command again within 30 seconds to do it.");
                    return true;
                }
                job(sender, "a backup is being deleted", () -> {
                    if (!files.delete(id)) return "That backup is gone already.";
                    audit.record(sender.getName(), "backup.delete", id, "");
                    return "Deleted backup " + id + ".";
                });
            }
            case "restore" -> restore(sender, find(id));
            case "cancel" -> job(sender, "a restore is being called off", () -> {
                if (!files.cancelRestore()) return "No restore was planned.";
                audit.record(sender.getName(), "backup.cancel", "", "");
                return "The restore is called off. Nothing changes at the next start.";
            });
            case "unpack" -> job(sender, "worlds are being unpacked", () -> {
                Path to = files.unpackWorlds(id, settings.getInt("backups.min-free-gb") * GB);
                audit.record(sender.getName(), "backup.unpack", id, "");
                return "The worlds are in " + to + ". To use one: stop the server, move the current world folder away, and put this one in its place.";
            });
            default -> Msg.info(sender, "/backup list | create [note] | worlds [note] | info|verify|delete|restore <name> | cancel | unpack <name>");
        }
        return true;
    }

    private Info find(String id) {
        return known.stream().filter(i -> i.id().equals(id)).findFirst().orElse(null);
    }

    private interface Job {
        String run() throws IOException, BackupException;
    }

    private void job(CommandSender sender, String what, Job job) {
        if (working != null) {
            Msg.err(sender, "Not now: " + working + ".");
            return;
        }
        working = what;
        worker.execute(() -> {
            String said;
            try {
                said = job.run();
            } catch (IOException | BackupException | RuntimeException e) {
                said = "That did not work: " + e.getMessage() + ".";
            }
            known = files.list();
            String text = said;
            Tasks.sync(plugin, () -> {
                working = null;
                Msg.info(sender, text);
            });
        });
    }

    private void list(CommandSender to) {
        if (known.isEmpty()) Msg.info(to, "There are no backups yet. /backup create makes one of Minecord's data, /backup worlds also of the worlds.");
        for (Info i : known.subList(0, Math.min(15, known.size()))) {
            Msg.raw(to, "§f" + i.id() + " §7" + Durations.format(Math.max(0, now() - i.at())) + " ago, " + size(i.bytes()) + (i.worlds() ? ", §fwith worlds§7" : "") + ", "
                    + (i.automatic() ? "automatic" : "by " + i.by()) + (i.note().isEmpty() ? "" : ": " + i.note()));
        }
        long every = settings.getInt("backups.every-hours");
        Msg.info(to, (working == null ? "" : "Right now " + working + ". ") + (every == 0 ? "Automatic backups are off." : "Automatic ones every " + every + " hours, the last " + settings.getInt("backups.keep") + " are kept."));
        String waiting = files.pendingRestore();
        if (waiting != null) Msg.info(to, "§eBackup " + waiting + " is put back at the next start. /backup cancel calls that off.");
    }

    private void info(CommandSender to, Info i) {
        Msg.info(to, "Backup §f" + i.id() + "§7, made " + Durations.format(Math.max(0, now() - i.at())) + " ago " + (i.automatic() ? "automatically" : "by " + i.by()) + " with Minecord " + i.version() + ", " + size(i.bytes()) + ".");
        if (!i.note().isEmpty()) Msg.info(to, "Note: " + i.note());
        Msg.info(to, "It has Minecord's database and settings, without the bot token" + (i.worlds() ? ", and the worlds." : ". The worlds are not in it."));
        if (i.moved() > 0) Msg.info(to, i.moved() + " world files changed while they were copied.");
        Msg.info(to, "SHA-256: " + i.sha256());
    }

    private void restore(CommandSender sender, Info i) {
        if (!confirm.check(sender.getName(), "restore " + i.id())) {
            Msg.info(sender, "§eThis puts back Minecord's data from " + Durations.format(Math.max(0, now() - i.at())) + " ago at the next start.");
            Msg.info(sender, "Everything Minecord stored since then is replaced: money, homes, claims, clans, punishments, links and settings. The worlds and what players carry stay as they are now, so items that were sold, stored or cashed in since then can exist twice or be missing.");
            Msg.info(sender, "What is there now is kept in a folder beside it. Type the command again within 30 seconds to go on.");
            return;
        }
        String by = sender.getName();
        job(sender, "a restore is being prepared", () -> {
            files.prepareRestore(i.id(), by, schema, now());
            audit.record(by, "backup.restore", i.id(), "planned for the next start");
            alerts.raise(Kind.BACKUP, "restore " + i.id(), by + " planned to put back backup " + i.id() + " at the next start.");
            return "Backup " + i.id() + " passed the check and is put back at the next start. Restart when you are ready, or use /backup cancel.";
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(PERMISSION)) return List.of();
        if (args.length == 1) return Lookup.matching(List.of("list", "create", "worlds", "info", "verify", "delete", "restore", "cancel", "unpack"), args);
        return args.length == 2 && List.of("info", "verify", "delete", "restore", "unpack").contains(args[0].toLowerCase(Locale.ROOT))
                ? Lookup.matching(known.stream().map(Info::id).toList(), args) : List.of();
    }
}
