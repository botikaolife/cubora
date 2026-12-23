package com.mcserver.discordbot.game.social;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.game.util.Toggles;
import com.mcserver.discordbot.settings.SettingsService;
import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The {@code social} module: {@code /msg}, {@code /reply}, {@code /ignore}, {@code /nick}, {@code /socialspy} and
 * {@code /msgtoggle}. Sub-features switch on their own: {@code social.msg}, {@code social.ignore},
 * {@code social.nick} and {@code social.socialspy}.
 *
 * <p>Ignore lists and nicknames are stored; they are loaded when a player joins and kept in memory while they are
 * online. Ignoring someone hides their private messages and their public chat. Staff with
 * {@value #IGNORE_EXEMPT} cannot be ignored. Social spy and "not accepting messages" last for the session only.
 */
public final class SocialModule implements CommandExecutor, TabCompleter, Listener {

    public static final String IGNORE_EXEMPT = "minecord.social.ignore.exempt";
    public static final String MSG_BYPASS = "minecord.social.msg.bypass";
    public static final String NICK_COLOUR = "minecord.social.nick.colour";
    public static final String NICK_OTHERS = "minecord.social.nick.others";

    private final Plugin plugin;
    private final Database db;
    private final SettingsService settings;
    private final SocialStore store;
    private final PlayerDirectory directory;

    private final Map<UUID, Map<UUID, String>> ignores = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> lastPartner = new ConcurrentHashMap<>();
    private final Set<UUID> spies = ConcurrentHashMap.newKeySet();
    private final Set<UUID> closed = ConcurrentHashMap.newKeySet();

    public SocialModule(Plugin plugin, Database db, SettingsService settings, SocialStore store, PlayerDirectory directory) {
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        this.store = store;
        this.directory = directory;
    }

    /** Module start: load everyone online. */
    public void start() {
        for (Player p : Bukkit.getOnlinePlayers()) load(p);
    }

    /** Module stop: forget session state and put real names back. Stored ignores and nicknames stay. */
    public void stop() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.setDisplayName(p.getName());
            p.setPlayerListName(p.getName());
        }
        ignores.clear();
        lastPartner.clear();
        spies.clear();
        closed.clear();
    }

    /** True when {@code viewer} ignores {@code speaker}. Thread-safe; used from async chat. */
    public boolean ignores(UUID viewer, UUID speaker) {
        Map<UUID, String> list = ignores.get(viewer);
        return list != null && list.containsKey(speaker) && settings.getBoolean("social.ignore");
    }

    /** Shows a private group message (party or clan chat) to staff with social spy on who are not in the group. */
    public void spy(java.util.Collection<UUID> group, String line) {
        if (!settings.getBoolean("social.socialspy")) return;
        for (UUID id : spies) {
            Player spy = group.contains(id) ? null : Bukkit.getPlayer(id);
            if (spy != null) spy.sendMessage("\u00a78[Spy] " + line);
        }
    }

    private void load(Player p) {
        UUID id = p.getUniqueId();
        Tasks.db(plugin, db, () -> new Object[] {store.ignores(id), store.nickname(id)}, loaded -> {
            if (loaded == null || !p.isOnline()) return;
            @SuppressWarnings("unchecked") Map<UUID, String> list = (Map<UUID, String>) loaded[0];
            ignores.put(id, new ConcurrentHashMap<>(list));
            applyNick(p, (String) loaded[1]);
        });
    }

    private void applyNick(Player p, String nick) {
        if (nick == null || !settings.getBoolean("social.nick")) {
            p.setDisplayName(p.getName());
            p.setPlayerListName(p.getName());
            return;
        }
        String shown = SocialRules.colour(nick) + "\u00a7r";
        p.setDisplayName(shown);
        p.setPlayerListName(shown);
    }

    // ---- commands ------------------------------------------------------------------------------------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "msg" -> msg(sender, args);
            case "reply" -> reply(sender, args);
            case "ignore" -> ignore(sender, args);
            case "nick" -> nick(sender, args);
            case "socialspy" -> spy(sender);
            case "msgtoggle" -> toggle(sender);
            default -> Msg.err(sender, "Unknown command.");
        }
        return true;
    }

    private void msg(CommandSender sender, String[] args) {
        if (!Toggles.on(settings, sender, "social.msg", "Private messages")) return;
        if (args.length < 2) {
            Msg.info(sender, "Usage: /msg <player> <message>");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null || (sender instanceof Player p && !p.canSee(target))) {
            Msg.err(sender, args[0] + " is not online.");
            return;
        }
        send(sender, target, SocialRules.message(args, 1));
    }

    private void reply(CommandSender sender, String[] args) {
        if (!Toggles.on(settings, sender, "social.msg", "Private messages")) return;
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can reply.");
            return;
        }
        UUID partner = lastPartner.get(player.getUniqueId());
        Player target = partner == null ? null : Bukkit.getPlayer(partner);
        if (target == null || !player.canSee(target)) {
            Msg.err(sender, "Nobody to reply to.");
            return;
        }
        if (args.length == 0) {
            Msg.info(sender, "Usage: /reply <message>");
            return;
        }
        send(sender, target, SocialRules.message(args, 0));
    }

    private void send(CommandSender sender, Player target, String text) {
        if (text == null) {
            Msg.err(sender, "Write a message.");
            return;
        }
        if (target == sender) {
            Msg.err(sender, "You can't message yourself.");
            return;
        }
        boolean bypass = sender.hasPermission(MSG_BYPASS);
        if (sender instanceof Player p) {
            if (!bypass && closed.contains(target.getUniqueId())) {
                Msg.err(sender, target.getName() + " is not accepting private messages.");
                return;
            }
            if (!bypass && ignores(target.getUniqueId(), p.getUniqueId())) {
                Msg.err(sender, target.getName() + " is not accepting private messages from you.");
                return;
            }
            lastPartner.put(p.getUniqueId(), target.getUniqueId());
            lastPartner.put(target.getUniqueId(), p.getUniqueId());
        }
        String from = sender instanceof Player p ? p.getDisplayName() : "Console";
        sender.sendMessage("\u00a77[me -> " + target.getDisplayName() + "\u00a77] \u00a7f" + text);
        target.sendMessage("\u00a77[" + from + "\u00a77 -> me] \u00a7f" + text);
        if (!settings.getBoolean("social.socialspy")) return;
        String spyLine = "\u00a78[Spy] \u00a77" + sender.getName() + " -> " + target.getName() + ": \u00a7f" + text;
        for (UUID id : spies) {
            Player spy = Bukkit.getPlayer(id);
            if (spy != null && spy != sender && spy != target) spy.sendMessage(spyLine);
        }
    }

    private void ignore(CommandSender sender, String[] args) {
        if (!Toggles.on(settings, sender, "social.ignore", "Ignoring players")) return;
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can ignore someone.");
            return;
        }
        Map<UUID, String> list = ignores.computeIfAbsent(player.getUniqueId(), k -> new ConcurrentHashMap<>());
        if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
            Msg.info(sender, list.isEmpty() ? "You ignore nobody. Use /ignore <player>." : "You ignore: " + String.join(", ", list.values())
                    + ". /ignore <player> again to stop.");
            return;
        }
        String name = args[0];
        Player online = Bukkit.getPlayerExact(name);
        if (online == player) {
            Msg.err(sender, "You can't ignore yourself.");
            return;
        }
        if (online != null && online.hasPermission(IGNORE_EXEMPT)) {
            Msg.err(sender, online.getName() + " is staff and cannot be ignored.");
            return;
        }
        Tasks.db(plugin, db, () -> online != null ? new PlayerDirectory.Known(online.getUniqueId(), online.getName()) : directory.find(name), who -> {
            if (who == null) {
                Msg.err(sender, "No player called " + name + " has been here.");
                return;
            }
            long now = Instant.now().getEpochSecond();
            UUID owner = player.getUniqueId();
            if (list.remove(who.uuid()) != null) {
                db.async(() -> store.removeIgnore(owner, who.uuid()));
                Msg.ok(sender, "You no longer ignore " + who.name() + ".");
            } else {
                list.put(who.uuid(), who.name());
                db.async(() -> store.addIgnore(owner, who.uuid(), who.name(), now));
                Msg.ok(sender, "You now ignore " + who.name() + ": no private messages or chat from them. /ignore " + who.name() + " again to stop.");
            }
        });
    }

    private void nick(CommandSender sender, String[] args) {
        if (!Toggles.on(settings, sender, "social.nick", "Nicknames")) return;
        if (args.length == 0) {
            Msg.info(sender, "Usage: /nick <nickname|off> [player]");
            return;
        }
        Player target;
        if (args.length > 1) {
            if (!sender.hasPermission(NICK_OTHERS)) {
                Msg.err(sender, "You may only change your own nickname.");
                return;
            }
            target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                Msg.err(sender, args[1] + " is not online.");
                return;
            }
        } else if (sender instanceof Player p) {
            target = p;
        } else {
            Msg.err(sender, "Usage from the console: /nick <nickname|off> <player>");
            return;
        }
        UUID id = target.getUniqueId();
        long now = Instant.now().getEpochSecond();
        if (args[0].equalsIgnoreCase("off")) {
            db.async(() -> store.setNickname(id, null, now));
            applyNick(target, null);
            Msg.ok(sender, "Nickname removed.");
            return;
        }
        SocialRules.Nick nick = SocialRules.nick(args[0], (int) settings.getInt("social.nick-max-length"), sender.hasPermission(NICK_COLOUR));
        if (!nick.ok()) {
            Msg.err(sender, nick.error());
            return;
        }
        String visible = SocialRules.strip(nick.value());
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (other != target && other.getName().equalsIgnoreCase(visible)) {
                Msg.err(sender, "That is another player's name.");
                return;
            }
        }
        db.async(() -> store.setNickname(id, nick.value(), now));
        applyNick(target, nick.value());
        Msg.ok(sender, "Nickname set to " + SocialRules.colour(nick.value()) + "\u00a7a.");
    }

    private void spy(CommandSender sender) {
        if (!Toggles.on(settings, sender, "social.socialspy", "Social spy")) return;
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can use social spy.");
            return;
        }
        boolean on = spies.add(player.getUniqueId());
        if (!on) spies.remove(player.getUniqueId());
        Msg.ok(sender, "Social spy " + (on ? "on: you see private messages between other players." : "off."));
    }

    private void toggle(CommandSender sender) {
        if (!Toggles.on(settings, sender, "social.msg", "Private messages")) return;
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can do that.");
            return;
        }
        boolean nowClosed = closed.add(player.getUniqueId());
        if (!nowClosed) closed.remove(player.getUniqueId());
        Msg.ok(sender, nowClosed ? "You no longer receive private messages (staff can still reach you)." : "You receive private messages again.");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        boolean players = (name.equals("msg") || name.equals("ignore")) && args.length == 1 || name.equals("nick") && args.length == 2;
        if (!players) return List.of();
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (sender instanceof Player self && !self.canSee(p)) continue;
            if (p.getName().toLowerCase(Locale.ROOT).startsWith(typed)) out.add(p.getName());
        }
        return out;
    }

    // ---- listener ------------------------------------------------------------------------------------

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        load(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        ignores.remove(id);
        lastPartner.remove(id);
        spies.remove(id);
        closed.remove(id);
    }

    /** People who ignore the speaker do not see their chat. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        UUID speaker = event.getPlayer().getUniqueId();
        if (event.getPlayer().hasPermission(IGNORE_EXEMPT)) return;
        event.viewers().removeIf(v -> v instanceof Player p && ignores(p.getUniqueId(), speaker));
    }
}
