package com.mcserver.discordbot.game.mode;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingException;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What hearts and lives share: loading a player's amount, eliminating at zero, seasons and the lists. */
abstract class LifeModule implements Listener, CommandExecutor, TabCompleter {

    protected final Plugin plugin;
    protected final Database db;
    protected final SettingsService settings;
    protected final LifeStore store;
    protected final EliminationGuard guard;
    protected final PlayerDirectory directory;
    protected final AuditLog audit;
    private final String id;
    private final LifeStore.Mode mode;
    private volatile boolean running;

    LifeModule(String id, LifeStore.Mode mode, Plugin plugin, Database db, SettingsService settings, LifeStore store, EliminationGuard guard,
               PlayerDirectory directory, AuditLog audit) {
        this.id = id;
        this.mode = mode;
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        this.store = store;
        this.guard = guard;
        this.directory = directory;
        this.audit = audit;
    }

    abstract LifeStore.Rules rules();

    /** Shows the player's amount in the game (the health bar for hearts). */
    abstract void show(Player player, LifeStore.Entry entry);

    /** "3 lives", "10 hearts". */
    abstract String text(int amount);

    static long now() {
        return Instant.now().getEpochSecond();
    }

    String season() {
        return settings.get(id + ".season");
    }

    boolean on(String key) {
        return settings.getBoolean(id + "." + key);
    }

    int number(String key) {
        return (int) settings.getInt(id + "." + key);
    }

    /** 0 when running out has a consequence, 1 when both consequences are switched off. */
    int floor() {
        return on("zero-spectate") || on("zero-ban") ? 0 : 1;
    }

    public void start() {
        running = true;
        for (Player p : Bukkit.getOnlinePlayers()) refresh(p);
    }

    public void stop() {
        running = false;
        for (Player p : Bukkit.getOnlinePlayers()) {
            hide(p);
            guard.release(p);
        }
    }

    abstract void hide(Player player);

    /** Reads the player's amount and applies it. */
    void refresh(Player player) {
        UUID uuid = player.getUniqueId();
        String name = player.getName();
        String season = season();
        LifeStore.Rules rules = rules();
        Tasks.db(plugin, db, () -> store.load(mode, season, uuid, name, rules, now()), entry -> {
            Player online = Bukkit.getPlayer(uuid);
            if (entry != null && online != null) apply(online, entry);
        });
    }

    /** @param off this module does not count in this world, by name @param several there are other worlds to play in */
    public void worlds(java.util.function.Predicate<String> off, java.util.function.BooleanSupplier several) {
        this.offIn = off;
        this.several = several;
    }

    private java.util.function.Predicate<String> offIn = w -> false;
    private java.util.function.BooleanSupplier several = () -> false;

    /** Being out counts only in the worlds where this module is on. */
    public void changedWorld(Player player) {
        if (!running) return;
        if (offIn.test(player.getWorld().getName())) leave(player);
        else refresh(player);
    }

    private void leave(Player player) {
        hide(player);
        if (guard.isOutBy(player, id)) guard.letGo(player);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onWorld(PlayerChangedWorldEvent event) {
        changedWorld(event.getPlayer());
    }

    void apply(Player player, LifeStore.Entry entry) {
        if (!running || player.isDead()) return; // a dead player is handled when they respawn
        if (offIn.test(player.getWorld().getName())) {
            leave(player);
            return;
        }
        if (entry.out() && on("zero-ban") && !several.getAsBoolean()) {
            player.kickPlayer(outMessage(entry));
            return;
        }
        if (entry.out() && floor() == 0) {
            guard.eliminate(player, id);
            return;
        }
        guard.release(player);
        show(player, entry);
    }

    private String outMessage(LifeStore.Entry entry) {
        return "You ran out of " + (mode == LifeStore.Mode.HEARTS ? "hearts" : "lives")
                + (entry.outBy().isEmpty() ? "" : " (" + entry.outBy() + ")") + ".\nSomeone can bring you back.";
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED || !on("zero-ban") || several.getAsBoolean()) return;
        LifeStore.Entry e;
        try {
            e = store.peek(mode, season(), event.getUniqueId(), rules(), now());
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("Could not check " + id + " at login: " + ex.getMessage());
            return; // checked again on join
        }
        if (e != null && e.out()) event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED, outMessage(e));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        refresh(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        Tasks.sync(plugin, () -> { if (player.isOnline()) refresh(player); });
    }

    void announce(String text) {
        if (on("announce")) Bukkit.broadcastMessage(text);
    }

    // ---- shared subcommands

    void showOne(CommandSender sender, String name) {
        LifeStore.Rules rules = rules();
        String season = season();
        Lookup.player(plugin, db, directory, sender, name, who -> Tasks.db(plugin, db, () -> store.load(mode, season, who.uuid(), who.name(), rules, now()), e -> {
            if (e == null) Msg.err(sender, "Could not read that (database error).");
            else Msg.info(sender, e.name() + " has " + text(e.amount()) + (e.out() ? " and is out" : "") + (mode == LifeStore.Mode.HEARTS ? ", " + e.kills() + " kills" : "") + ".");
        }));
    }

    void list(CommandSender sender, boolean outOnly) {
        String season = season();
        Tasks.db(plugin, db, () -> outOnly ? store.eliminated(mode, season, 20) : store.top(mode, season, 10), rows -> {
            if (rows == null) Msg.err(sender, "Could not load the list (database error).");
            else if (rows.isEmpty()) Msg.info(sender, outOnly ? "Nobody is out." : "Nobody is on the list yet.");
            else {
                Msg.raw(sender, "§6" + (outOnly ? "Eliminated" : "Leaderboard") + " §7(season " + season + ")");
                int rank = 0;
                for (LifeStore.Entry e : rows) {
                    Msg.raw(sender, "§7" + ++rank + ". §f" + e.name() + (outOnly ? (e.outBy().isEmpty() ? "" : " §7- " + e.outBy()) : " §7- §a" + text(e.amount())
                            + (e.out() ? " §c(out)" : "")));
                }
            }
        });
    }

    /** {@code set <player> <amount>}, staff only and audited. */
    void set(CommandSender sender, String[] args) {
        int amount;
        try {
            amount = Integer.parseInt(args.length == 3 ? args[2] : "x");
        } catch (NumberFormatException e) {
            Msg.info(sender, "Usage: set <player> <amount>");
            return;
        }
        LifeStore.Rules rules = rules();
        String season = season();
        Lookup.player(plugin, db, directory, sender, args[1], who -> Tasks.db(plugin, db,
                () -> store.set(mode, season, who.uuid(), who.name(), amount, sender.getName(), rules, now()), e -> {
                    if (e == null) {
                        Msg.err(sender, "Could not save that (database error). Nothing changed.");
                        return;
                    }
                    audit.record(sender.getName(), id + "-set", who.name(), text(e.amount()));
                    Player online = Bukkit.getPlayer(who.uuid());
                    if (online != null) apply(online, e);
                    Msg.ok(sender, who.name() + " now has " + text(e.amount()) + ".");
                }));
    }

    /** {@code season <name>}: starts everyone fresh. The old season stays stored and comes back with its name. */
    void season(CommandSender sender, String name, com.mcserver.discordbot.game.util.Confirm confirm) {
        if (name.isEmpty()) {
            Msg.info(sender, "The season is " + season() + ". A new name starts everyone fresh: season <name>");
            return;
        }
        if (!confirm.check(sender.getName(), "season " + name)) {
            Msg.info(sender, "Everyone starts fresh in season " + name + ", and eliminated players return. Season " + season()
                    + " is kept. Type the command again within 30 seconds to confirm.");
            return;
        }
        String old = season();
        try {
            settings.set(id + ".season", name, sender.getName());
        } catch (SettingException e) {
            Msg.err(sender, e.getMessage());
            return;
        }
        audit.record(sender.getName(), id + "-season", name, "was " + old);
        for (Player p : Bukkit.getOnlinePlayers()) refresh(p);
        Msg.ok(sender, "Season " + name + " has started.");
    }

    static List<String> matching(List<String> options, String[] args) {
        return Lookup.matching(options, args);
    }
}
