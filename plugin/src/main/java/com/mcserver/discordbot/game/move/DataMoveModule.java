package com.mcserver.discordbot.game.move;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.economy.EconomyService;
import com.mcserver.discordbot.game.home.HomeStore;
import com.mcserver.discordbot.game.ops.FileAccess;
import com.mcserver.discordbot.game.teleport.WarpStore;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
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
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The {@code datamove} module: {@code /datamove} takes over homes, warps and money from EssentialsX, or money from any
 * plugin behind Vault, and exports Minecord's own data. Shows what would happen first; a copy of the database is made
 * before anything is written.
 */
public final class DataMoveModule implements CommandExecutor, TabCompleter {

    public static final String PERMISSION = "minecord.datamove";
    private static final int PLAYERS_PER_TICK = 25;
    private static final int SHOWN = 5;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final EconomyService economy;
    private final HomeStore homes;
    private final WarpStore warps;
    private final AuditLog audit;
    private final Predicate<String> running;
    private final MoveStore store;
    private boolean busy;
    private BukkitTask asking;

    public DataMoveModule(Plugin plugin, Database db, GameConfig config, EconomyService economy, HomeStore homes, WarpStore warps, AuditLog audit, Predicate<String> running) {
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.economy = economy;
        this.homes = homes;
        this.warps = warps;
        this.audit = audit;
        this.running = running;
        this.store = new MoveStore(db, economy.store());
    }

    public void stop() {
        if (asking != null) asking.cancel();
        asking = null;
        busy = false;
    }

    private Path essentials() {
        return plugin.getDataFolder().toPath().resolveSibling("Essentials");
    }

    private Path folder() throws IOException {
        Path f = plugin.getDataFolder().toPath().resolve("datamove");
        Files.createDirectories(f);
        return f;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERMISSION)) {
            Msg.err(sender, "You don't have permission.");
            return true;
        }
        String what = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        List<String> more = Arrays.stream(args).skip(1).map(a -> a.toLowerCase(Locale.ROOT)).toList();
        switch (what) {
            case "essentials", "vault" -> {
                if (!List.of("replace", "confirm").containsAll(more)) help(sender);
                else if (free(sender)) read(sender, what, more.contains("replace"), more.contains("confirm"));
            }
            case "export" -> {
                if (more.size() > 1 || !List.of("csv", "json").containsAll(more)) help(sender);
                else if (free(sender)) export(sender, more.contains("json"));
            }
            default -> help(sender);
        }
        return true;
    }

    private void help(CommandSender to) {
        Msg.info(to, "/datamove essentials shows which homes, warps and money EssentialsX has" + (Files.isDirectory(essentials()) ? "." : " (not found on this server)."));
        OtherMoney other = OtherMoney.find(plugin);
        Msg.info(to, "/datamove vault shows the money in another money plugin" + (other == null ? " (none found)." : " (" + other.name + ")."));
        Msg.info(to, "Add confirm to take it over. Add replace to also overwrite what Minecord already has.");
        Msg.info(to, "/datamove export [csv|json] writes players, balances, homes, warps, claims and clans to files.");
    }

    private boolean free(CommandSender to) {
        if (busy) Msg.err(to, "The last one is still working. Wait for its message.");
        return !busy;
    }

    // ---- taking over

    private void read(CommandSender to, String what, boolean replace, boolean confirmed) {
        Consumer<Incoming> then = in -> {
            if (in == null) {
                busy = false;
                Msg.err(to, "It could not be read. The console says why.");
            } else if (confirmed) write(to, in, what, replace);
            else preview(to, in, what, replace);
        };
        if (what.equals("vault")) {
            OtherMoney other = OtherMoney.find(plugin);
            if (other == null) {
                Msg.err(to, "No other money plugin is running behind Vault.");
                return;
            }
            busy = true;
            Msg.info(to, "Reading...");
            ask(other, then);
            return;
        }
        Path from = essentials();
        if (!Files.isDirectory(from)) {
            Msg.err(to, "There is no plugins/Essentials folder on this server.");
            return;
        }
        Map<String, String> worlds = new HashMap<>();
        for (World w : Bukkit.getWorlds()) {
            worlds.put(w.getName(), w.getName());
            worlds.put(w.getUID().toString(), w.getName());
        }
        busy = true;
        Msg.info(to, "Reading...");
        work(() -> {
            try {
                return EssentialsFiles.read(from, worlds::get);
            } catch (IOException e) {
                throw new IllegalStateException(e.getMessage(), e);
            }
        }, then);
    }

    private <T> void work(Supplier<T> job, Consumer<T> then) {
        Tasks.db(plugin, db, job, then);
    }

    /** A few players per tick: some plugins read a file for each. */
    private void ask(OtherMoney other, Consumer<Incoming> then) {
        OfflinePlayer[] all = Bukkit.getOfflinePlayers();
        Incoming in = new Incoming(other.name);
        int[] next = {0};
        asking = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            Incoming result = in;
            try {
                for (int i = 0; i < PLAYERS_PER_TICK && next[0] < all.length; i++, next[0]++) {
                    OfflinePlayer p = all[next[0]];
                    Long cents = other.cents(p);
                    if (cents != null) in.people.add(new Incoming.Person(p.getUniqueId(), p.getName(), cents, Map.of()));
                }
                if (next[0] < all.length) return;
            } catch (RuntimeException | LinkageError e) {
                plugin.getLogger().warning(other.name + " could not say what everyone has: " + e);
                result = null;
            }
            asking.cancel();
            asking = null;
            then.accept(result);
        }, 1, 1);
    }

    private void preview(CommandSender to, Incoming in, String what, boolean replace) {
        work(() -> {
            int have = 0;
            for (Incoming.Person p : in.people) if (p.cents() != null && economy.store().find(p.id()) != null) have++;
            return have;
        }, have -> {
            busy = false;
            Msg.info(to, in.from + " has " + in.accounts() + " balances (" + Money.format(in.money(), config.currencySymbol()) + "), " + in.homes() + " homes and " + in.warps.size() + " warps.");
            if (have != null && have > 0) {
                Msg.info(to, have + " of these players already have money in Minecord. " + (replace ? "It will be overwritten." : "They keep it, unless you add replace."));
            }
            if (in.lostPlaces > 0) Msg.info(to, in.lostPlaces + " homes or warps are in worlds that are not loaded and will be left out.");
            problems(to, in);
            Msg.info(to, "Nothing was changed. To take it over: /datamove " + what + (replace ? " replace" : "") + " confirm");
        });
    }

    private void problems(CommandSender to, Incoming in) {
        for (String p : in.problems.subList(0, Math.min(SHOWN, in.problems.size()))) Msg.raw(to, "§8- §e" + p);
        if (in.problems.size() > SHOWN) {
            Msg.info(to, (in.problems.size() - SHOWN) + " more are in the console.");
            in.problems.forEach(p -> plugin.getLogger().warning(p));
        }
    }

    private void write(CommandSender to, Incoming in, String what, boolean replace) {
        String by = to.getName();
        boolean money = running.test("economy");
        List<UUID> online = Bukkit.getOnlinePlayers().stream().map(Player::getUniqueId).toList();
        work(() -> {
            Path copy;
            try {
                copy = folder().resolve("before-" + what + "-" + LocalDateTime.now().format(STAMP) + ".db");
                db.copyTo(copy.toFile());
                FileAccess.ownerOnly(copy);
            } catch (IOException | RuntimeException e) {
                plugin.getLogger().warning("Nothing was moved, because the database could not be copied first: " + e.getMessage());
                return null;
            }
            long now = Instant.now().getEpochSecond();
            MoveStore.Done d = store.write(in, replace, by, now);
            audit.write(by, "datamove." + what, in.from, d.accounts() + " balances, " + d.homes() + " homes, " + d.warps() + " warps" + (replace ? ", replacing" : ""), now);
            warps.load();
            if (money) online.forEach(economy::refreshNow);
            return d;
        }, d -> {
            busy = false;
            if (d == null) {
                Msg.err(to, "Nothing was changed. The console says why.");
                return;
            }
            if (running.test("homes")) for (Player p : Bukkit.getOnlinePlayers()) homes.loadAsync(p.getUniqueId());
            Msg.ok(to, "Taken over from " + in.from + ": " + d.accounts() + " balances, " + d.homes() + " homes and " + d.warps() + " warps.");
            if (d.kept() > 0) Msg.info(to, d.kept() + " were already in Minecord and stayed as they are.");
            Msg.info(to, "The database from before is in plugins/Minecord/datamove. Delete it when you are happy with the result.");
            problems(to, in);
        });
    }

    // ---- export

    private void export(CommandSender to, boolean json) {
        busy = true;
        String name = "export-" + LocalDateTime.now().format(STAMP);
        String by = to.getName();
        work(() -> {
            try {
                Path f = folder().resolve(name);
                Map<String, Integer> rows = ExportWriter.write(db, f, json);
                audit.write(by, "datamove.export", name, json ? "json" : "csv", Instant.now().getEpochSecond());
                return rows;
            } catch (IOException e) {
                throw new IllegalStateException(e.getMessage(), e);
            }
        }, rows -> {
            busy = false;
            if (rows == null) {
                Msg.err(to, "The export failed. The console says why.");
                return;
            }
            StringBuilder said = new StringBuilder();
            rows.forEach((table, n) -> said.append(said.isEmpty() ? "" : ", ").append(table.replace('_', ' ')).append(' ').append(n));
            Msg.ok(to, "Written to plugins/Minecord/datamove/" + name + ": " + said + ".");
            Msg.info(to, "These files say who plays here and what they have. Don't make them public.");
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(PERMISSION)) return List.of();
        if (args.length == 1) return Lookup.matching(List.of("essentials", "vault", "export"), args);
        return Lookup.matching(args[0].equalsIgnoreCase("export") ? List.of("csv", "json") : List.of("replace", "confirm"), args);
    }
}
