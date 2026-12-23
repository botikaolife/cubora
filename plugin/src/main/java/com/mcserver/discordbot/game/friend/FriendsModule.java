package com.mcserver.discordbot.game.friend;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.group.AskLimits;
import com.mcserver.discordbot.game.group.Clickable;
import com.mcserver.discordbot.game.group.Privacy;
import com.mcserver.discordbot.game.group.PrivacyCommand;
import com.mcserver.discordbot.game.social.SocialModule;
import com.mcserver.discordbot.game.teleport.TeleportService;
import com.mcserver.discordbot.game.teleport.TpaRegistry;
import com.mcserver.discordbot.game.teleport.TpaService;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.game.util.Toggles;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * The {@code friends} module: friend requests (also to players who are offline), a friend list, join and leave notices
 * and teleporting to friends. Everything is kept in memory on the main thread and written straight through; if a
 * write fails the stored state is loaded again.
 */
public final class FriendsModule implements CommandExecutor, TabCompleter, Listener {

    private static final long DECLINED_MILLIS = 24 * 3600_000L;

    private final Plugin plugin;
    private final Database db;
    private final SettingsService settings;
    private final FriendStore store;
    private final PlayerDirectory directory;
    private final Privacy privacy;
    private final SocialModule social;
    private final TeleportService teleports;
    private final TpaService tpa;
    private final BooleanSupplier tpaOn;
    /** The requests themselves are stored; this only counts how often someone asks and remembers a "no". */
    private final AskLimits<UUID> limits = new AskLimits<>(0, DECLINED_MILLIS);
    private FriendBook book = new FriendBook();
    private boolean loaded;
    private final FriendMenus menus;

    public FriendsModule(Plugin plugin, Database db, SettingsService settings, FriendStore store, PlayerDirectory directory, Privacy privacy,
                         SocialModule social, TeleportService teleports, TpaService tpa, BooleanSupplier tpaOn) {
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        this.store = store;
        this.directory = directory;
        this.privacy = privacy;
        this.social = social;
        this.teleports = teleports;
        this.tpa = tpa;
        this.tpaOn = tpaOn;
        this.menus = new FriendMenus(this, settings, privacy);
    }

    public void start() {
        privacy.load();
        book = read();
        for (Player p : Bukkit.getOnlinePlayers()) book.name(p.getUniqueId(), p.getName());
        loaded = true;
    }

    public void stop() {
        loaded = false;
        book = new FriendBook();
        limits.clear();
    }

    FriendBook book() {
        return book;
    }

    private FriendBook read() {
        return store.load(now() - settings.getInt("friends.request-days") * 86400);
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    /** False while the module is off, so "friends only" then lets nobody in. */
    public boolean areFriends(UUID a, UUID b) {
        return loaded && book.areFriends(a, b);
    }

    private void save(Runnable write) {
        Tasks.db(plugin, db, () -> {
            write.run();
            return true;
        }, ok -> {
            if (ok != null || !loaded) return;
            plugin.getLogger().warning("A friend change could not be saved; loading the stored friends again.");
            Tasks.db(plugin, db, this::read, fresh -> {
                if (fresh == null || !loaded) return;
                book = fresh;
                for (Player p : Bukkit.getOnlinePlayers()) book.name(p.getUniqueId(), p.getName());
            });
        });
    }

    // ---- commands

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            Msg.err(sender, "Only players have friends here.");
            return true;
        }
        String sub = args.length == 0 ? settings.getBoolean("friends.menu") ? "menu" : "list" : args[0].toLowerCase(Locale.ROOT);
        String arg = args.length > 1 ? args[1] : "";
        switch (sub) {
            case "menu" -> menus.open(p);
            case "list" -> list(p);
            case "requests" -> requests(p);
            case "add" -> {
                if (arg.isEmpty()) Msg.info(p, "Usage: /friend add <player>");
                else Lookup.player(plugin, db, directory, p, arg, who -> add(p, who));
            }
            case "accept" -> accept(p, arg);
            case "deny" -> deny(p, arg);
            case "remove" -> remove(p, arg);
            case "tp" -> teleport(p, arg);
            case "privacy" -> PrivacyCommand.run(p, privacy, args, Privacy.Choice.FRIEND_REQUESTS, Privacy.Choice.FRIEND_ONLINE, Privacy.Choice.FRIEND_TELEPORT);
            default -> Msg.info(p, "/friend menu | list | add <player> | accept <player> | deny <player> | remove <player> | requests | tp <friend> | privacy");
        }
        return true;
    }

    private void add(Player p, PlayerDirectory.Known who) {
        if (!loaded || !p.isOnline()) return;
        UUID me = p.getUniqueId();
        UUID to = who.uuid();
        if (me.equals(to)) Msg.err(p, "You can't add yourself.");
        else if (book.areFriends(me, to)) Msg.info(p, who.name() + " already is your friend.");
        else if (book.hasRequest(to, me)) accept(p, who.name(), to);
        else if (book.hasRequest(me, to)) Msg.info(p, "You already asked " + who.name() + ". They can answer whenever they are online.");
        else if (full(p, me)) return;
        else if (!privacy.allows(to, Privacy.Choice.FRIEND_REQUESTS, me) || social.ignores(to, me)) Msg.err(p, who.name() + " does not take friend requests.");
        else {
            String no = AskLimits.refusal(limits.offer(me, to, me), who.name());
            if (no != null) {
                Msg.err(p, no);
                return;
            }
            long at = now();
            book.name(me, p.getName());
            book.name(to, who.name());
            book.request(me, to, at);
            save(() -> store.request(me, to, at));
            Msg.ok(p, "Asked " + who.name() + " to be friends.");
            Player other = Bukkit.getPlayer(to);
            if (other != null) {
                Msg.info(other, p.getName() + " wants to be your friend.");
                Clickable.answer(other, "/friend accept " + p.getName(), "/friend deny " + p.getName());
            }
        }
    }

    private boolean full(Player p, UUID me) {
        long max = settings.getInt("friends.max");
        if (book.count(me) < max) return false;
        Msg.err(p, "Your friend list is full (" + max + ").");
        return true;
    }

    /** The one open request to {@code p} that is meant; no name works when there is just one. */
    private UUID asked(Player p, String name, String usage) {
        List<UUID> open = book.requestsTo(p.getUniqueId());
        UUID from = name.isEmpty() && open.size() == 1 ? open.get(0) : book.named(open, name);
        if (from == null) Msg.err(p, open.isEmpty() ? "You have no friend requests." : name.isEmpty() ? "Usage: " + usage : "No friend request from " + name + ".");
        return from;
    }

    private void accept(Player p, String name) {
        UUID from = asked(p, name, "/friend accept <player>");
        if (from != null) accept(p, book.name(from), from);
    }

    private void accept(Player p, String name, UUID from) {
        UUID me = p.getUniqueId();
        if (full(p, me)) return;
        if (book.count(from) >= settings.getInt("friends.max")) {
            Msg.err(p, name + "'s friend list is full.");
            return;
        }
        book.befriend(me, from);
        save(() -> store.befriend(me, from, now()));
        Msg.ok(p, "You and " + name + " are friends now.");
        Player other = Bukkit.getPlayer(from);
        if (other != null) Msg.ok(other, p.getName() + " accepted your friend request.");
    }

    /** The other side is not told, so saying no is easy. */
    private void deny(Player p, String name) {
        UUID from = asked(p, name, "/friend deny <player>");
        if (from == null) return;
        UUID me = p.getUniqueId();
        book.unrequest(from, me);
        limits.decline(me, from);
        save(() -> store.unrequest(from, me));
        Msg.ok(p, "Declined.");
    }

    /** Ends a friendship, or takes back a request that has no answer yet. */
    private void remove(Player p, String name) {
        UUID me = p.getUniqueId();
        UUID friend = book.named(book.of(me), name);
        UUID asked = friend != null ? null : book.named(book.requestsFrom(me), name);
        if (friend != null) {
            book.unfriend(me, friend);
            save(() -> store.unfriend(me, friend));
            Msg.ok(p, book.name(friend) + " is no longer your friend.");
        } else if (asked != null) {
            book.unrequest(me, asked);
            save(() -> store.unrequest(me, asked));
            Msg.ok(p, "Took back your request to " + book.name(asked) + ".");
        } else Msg.err(p, name.isEmpty() ? "Usage: /friend remove <friend>" : name + " is not your friend.");
    }

    private void teleport(Player p, String name) {
        if (!Toggles.on(settings, p, "friends.teleport", "Teleporting to friends")) return;
        UUID friend = book.named(book.of(p.getUniqueId()), name);
        Player to = friend == null ? null : Bukkit.getPlayer(friend);
        String choice = friend == null ? "" : privacy.get(friend, Privacy.Choice.FRIEND_TELEPORT);
        if (friend == null) Msg.err(p, name.isEmpty() ? "Usage: /friend tp <friend>" : name + " is not your friend.");
        else if (to == null || !seen(p, to)) Msg.err(p, book.name(friend) + " is not online.");
        else if (choice.equals("off")) Msg.err(p, to.getName() + " does not let friends teleport to them.");
        else if (choice.equals("allow") && !to.isDead()) {
            teleports.teleport(p, to.getLocation(), "tpa", to.getName(), false, null);
            Msg.info(to, "Your friend " + p.getName() + " is teleporting to you.");
        } else if (!tpaOn.getAsBoolean()) Msg.err(p, to.getName() + " wants to be asked first, and teleport requests are off on this server.");
        else tpa.send(p, to, TpaRegistry.Type.TPA);
    }

    /** Online as far as this friend may know: not vanished, and not hiding from friends. */
    boolean seen(Player viewer, Player friend) {
        return viewer.canSee(friend) && privacy.get(friend.getUniqueId(), Privacy.Choice.FRIEND_ONLINE).equals("on");
    }

    private void list(Player p) {
        List<String> on = new ArrayList<>();
        List<String> off = new ArrayList<>();
        for (UUID u : book.of(p.getUniqueId())) {
            Player f = Bukkit.getPlayer(u);
            if (f != null && seen(p, f)) on.add(f.getName());
            else off.add(book.name(u));
        }
        if (on.isEmpty() && off.isEmpty()) Msg.info(p, "No friends yet. Ask someone with /friend add <player>.");
        else {
            on.sort(String.CASE_INSENSITIVE_ORDER);
            off.sort(String.CASE_INSENSITIVE_ORDER);
            Msg.info(p, "Friends (" + (on.size() + off.size()) + " of " + settings.getInt("friends.max") + ")");
            if (!on.isEmpty()) Msg.raw(p, "§7Online: §a" + String.join("§7, §a", on));
            if (!off.isEmpty()) Msg.raw(p, "§7Offline: §f" + String.join("§7, §f", off));
        }
        int open = book.requestsTo(p.getUniqueId()).size();
        if (open > 0) Msg.info(p, open + " open friend request" + (open == 1 ? "" : "s") + ": /friend requests");
    }

    private void requests(Player p) {
        List<UUID> in = book.requestsTo(p.getUniqueId());
        List<UUID> out = book.requestsFrom(p.getUniqueId());
        if (in.isEmpty() && out.isEmpty()) Msg.info(p, "No open friend requests.");
        int n = 0;
        for (UUID u : in) {
            if (++n > 10) {
                Msg.info(p, "and " + (in.size() - 10) + " more");
                break;
            }
            Msg.info(p, book.name(u) + " wants to be your friend.");
            Clickable.answer(p, "/friend accept " + book.name(u), "/friend deny " + book.name(u));
        }
        if (!out.isEmpty()) Msg.info(p, "Waiting for: " + String.join(", ", out.stream().map(book::name).toList()));
    }

    // ---- notices

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        book.name(p.getUniqueId(), p.getName());
        // A second later, so staff who join vanished stay hidden.
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!loaded || !p.isOnline()) return;
            int open = book.requestsTo(p.getUniqueId()).size();
            if (open > 0) Msg.info(p, "You have " + open + " friend request" + (open == 1 ? "" : "s") + ": /friend requests");
            notice(p, " is online.");
        }, 20);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        notice(e.getPlayer(), " left.");
    }

    private void notice(Player about, String text) {
        if (!settings.getBoolean("friends.notices")) return;
        for (UUID u : book.of(about.getUniqueId())) {
            Player to = Bukkit.getPlayer(u);
            if (to != null && seen(to, about)) Msg.info(to, "Your friend " + about.getName() + text);
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player p)) return List.of();
        if (args.length == 1) return Lookup.matching(List.of("menu", "list", "add", "accept", "deny", "remove", "requests", "tp", "privacy"), args);
        UUID me = p.getUniqueId();
        List<String> out = new ArrayList<>();
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "add" -> { if (args.length == 2) out.addAll(Lookup.visibleTo(p)); }
            case "accept", "deny" -> { if (args.length == 2) for (UUID u : book.requestsTo(me)) out.add(book.name(u)); }
            case "remove", "tp" -> { if (args.length == 2) for (UUID u : book.of(me)) out.add(book.name(u)); }
            case "privacy" -> out.addAll(PrivacyCommand.complete(args, Privacy.Choice.FRIEND_REQUESTS, Privacy.Choice.FRIEND_ONLINE, Privacy.Choice.FRIEND_TELEPORT));
            default -> { }
        }
        return Lookup.matching(out, args);
    }
}
