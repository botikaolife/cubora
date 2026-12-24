package com.mcserver.discordbot.game.doctor;

import com.mcserver.discordbot.config.PluginConfig;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.hook.HooksWiring;
import com.mcserver.discordbot.game.ops.BackupFiles;
import com.mcserver.discordbot.game.ops.FileAccess;
import com.mcserver.discordbot.game.ops.OpsWiring;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.ModuleDefinition;
import com.mcserver.discordbot.settings.ModuleManager;
import com.mcserver.discordbot.settings.SettingDefinition;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** {@code /cubora check} looks at the server before and after launch; {@code /cubora report} writes a file for support. */
public final class Doctor {

    static final String REPORT = "support-report.txt";
    private static final List<String> RIVALS = List.of("Essentials", "CMI", "DiscordSRV", "DiscordSRV-Ascension");

    private final JavaPlugin plugin;
    private final Database db;
    private final SettingsService settings;
    private final ModuleManager modules;
    private final HooksWiring hooks;
    private final OpsWiring ops;
    private final BooleanSupplier setupDone;
    private final int schema;
    private volatile Supplier<Checkup.Bot> bot = () -> Checkup.Bot.CONNECTING;

    public Doctor(JavaPlugin plugin, Database db, SettingsService settings, ModuleManager modules, HooksWiring hooks, OpsWiring ops, BooleanSupplier setupDone) {
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        this.modules = modules;
        this.hooks = hooks;
        this.ops = ops;
        this.setupDone = setupDone;
        this.schema = db.schemaVersion();
    }

    /** Set by the Discord side once it runs. */
    public void bot(Supplier<Checkup.Bot> state) {
        this.bot = state;
    }

    /** Reads everything and hands over the findings on the main thread; null when the database gave no answer. Main thread. */
    public void check(Consumer<List<Checkup.Finding>> then) {
        Supplier<Checkup.Facts> facts = look();
        Tasks.db(plugin, db, () -> Checkup.of(facts.get()), then);
    }

    /** Main thread for what Bukkit knows; the result reads the database. */
    private Supplier<Checkup.Facts> look() {
        String token = plugin.getConfig().getString("token", "");
        String fromSystem = PluginConfig.systemToken();
        boolean inFile = token != null && !token.isBlank() && !token.equals(PluginConfig.TOKEN_PLACEHOLDER);
        boolean any = inFile || fromSystem != null && !fromSystem.isBlank();
        Checkup.Bot state = any ? bot.get() : Checkup.Bot.NO_TOKEN;
        boolean backups = modules.isRunning("backups");
        long last = backups ? ops.backups.known().stream().mapToLong(BackupFiles.Info::at).max().orElse(0) : 0;
        List<String> failed = new ArrayList<>();
        for (ModuleDefinition m : modules()) if (modules.state(m.id()) == ModuleManager.State.FAILED) failed.add(m.id() + " (" + modules.reason(m.id()) + ")");
        List<String> rivals = RIVALS.stream().filter(r -> Bukkit.getPluginManager().isPluginEnabled(r)).toList();
        boolean online = Bukkit.getOnlineMode();
        boolean proxy = behindProxy();
        boolean passwords = modules.isRunning("login");
        int operators = Bukkit.getOperators().size();
        List<HooksWiring.State> states = hooks.states();
        String game = Bukkit.getMinecraftVersion();
        long free = plugin.getDataFolder().getUsableSpace() >> 20;
        long memory = Runtime.getRuntime().maxMemory() >> 20;
        boolean console = plugin.getConfig().getBoolean("server-admin.allow-console", false);
        String version = version();
        return () -> new Checkup.Facts(version, game, Runtime.version().feature(), state, inFile && FileAccess.othersCanRead(plugin.getDataFolder().toPath().resolve("config.yml")), online, proxy, passwords,
                backups, last, databaseProblem(), free, memory, operators, setupDone.getAsBoolean(), console, failed, states, rivals, Instant.now().getEpochSecond());
    }

    private List<ModuleDefinition> modules() {
        return settings.registry().modules();
    }

    @SuppressWarnings("deprecation") // the replacement does not exist on 1.20.1
    private String version() {
        return plugin.getDescription().getVersion();
    }

    private String databaseProblem() {
        String said = db.queryOne("PRAGMA quick_check(1)", r -> r.getString(1));
        return "ok".equals(said) ? null : said;
    }

    /** Whether Paper is told that a proxy checks the accounts. */
    private static boolean behindProxy() {
        try {
            if (org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(Path.of("spigot.yml").toFile()).getBoolean("settings.bungeecord")) return true;
            return org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(Path.of("config", "paper-global.yml").toFile()).getBoolean("proxies.velocity.enabled");
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ---- /cubora check and report

    public void show(CommandSender to) {
        check(all -> {
            if (all == null) {
                Msg.err(to, "The check could not be done. The console says why.");
                return;
            }
            Msg.info(to, "Cubora " + version() + " on Minecraft " + Bukkit.getMinecraftVersion() + ":");
            for (Checkup.Finding f : all) {
                Msg.raw(to, (f.level() == Checkup.Level.GOOD ? "§a✔ §7" : f.level() == Checkup.Level.NOTE ? "§e● §f" : "§c✖ §f") + f.text());
                if (!f.fix().isEmpty()) Msg.raw(to, "   §8" + f.fix());
            }
            Msg.info(to, summary(all));
        });
    }

    public static String summary(List<Checkup.Finding> all) {
        long fix = all.stream().filter(f -> f.level() == Checkup.Level.FIX).count();
        long note = all.stream().filter(f -> f.level() == Checkup.Level.NOTE).count();
        return (fix == 0 ? "Nothing has to be fixed" : fix + " to fix") + ", " + note + " to look at.";
    }

    public void report(CommandSender to) {
        String head = head();
        check(all -> {
            if (all == null) {
                Msg.err(to, "The report could not be made. The console says why.");
                return;
            }
            String text = head + "\nCheck\n" + all.stream().map(f -> "  [" + f.level().name().toLowerCase(java.util.Locale.ROOT) + "] " + f.text()).collect(Collectors.joining("\n")) + "\n";
            Path file = plugin.getDataFolder().toPath().resolve(REPORT);
            Tasks.db(plugin, db, () -> {
                try {
                    Files.writeString(file, text, StandardCharsets.UTF_8);
                    return true;
                } catch (IOException e) {
                    throw new IllegalStateException(e.getMessage(), e);
                }
            }, ok -> {
                if (ok == null) Msg.err(to, "The report could not be made. The console says why.");
                else Msg.ok(to, "Written to plugins/Cubora/" + REPORT + ". It has no token, names, addresses or ids in it. Read it before you share it.");
            });
        });
    }

    private String head() {
        StringBuilder sb = new StringBuilder("Cubora support report, ").append(Instant.now()).append('\n');
        sb.append("Cubora ").append(version()).append(", database v").append(schema).append('\n');
        sb.append("Server ").append(Bukkit.getName()).append(' ').append(Bukkit.getVersion()).append('\n');
        sb.append("Java ").append(Runtime.version()).append(", ").append(System.getProperty("os.name")).append(' ').append(System.getProperty("os.arch")).append('\n');
        sb.append("Plugins: ").append(Arrays.stream(Bukkit.getPluginManager().getPlugins()).map(p -> label(p)).sorted().collect(Collectors.joining(", "))).append('\n');
        sb.append("Modules that are on: ").append(modules().stream().filter(m -> modules.isRunning(m.id())).map(ModuleDefinition::id).collect(Collectors.joining(", "))).append('\n');
        // Values can hold ids or words of the owner, so of texts only the names are told.
        List<String> changed = new ArrayList<>();
        for (SettingDefinition s : settings.registry().settings()) {
            String now = settings.get(s.key());
            if (now == null || now.equals(s.defaultValue()) || s.key().endsWith(".enabled")) continue;
            changed.add(s.type() == com.mcserver.discordbot.settings.SettingType.STRING ? s.key() : s.key() + "=" + now);
        }
        return sb.append("Changed settings: ").append(changed.isEmpty() ? "none" : String.join(", ", changed)).append('\n').toString();
    }

    @SuppressWarnings("deprecation")
    private static String label(Plugin p) {
        return p.getName() + " " + p.getDescription().getVersion() + (p.isEnabled() ? "" : " (off)");
    }
}
