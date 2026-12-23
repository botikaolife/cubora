package com.mcserver.discordbot.game.clan;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.SavedLocation;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.chat.ChatFilterRules;
import com.mcserver.discordbot.game.clan.ClanBook.Clan;
import com.mcserver.discordbot.game.clan.ClanBook.Flag;
import com.mcserver.discordbot.game.clan.ClanBook.Member;
import com.mcserver.discordbot.game.clan.ClanBook.Role;
import com.mcserver.discordbot.game.clan.ClanBook.Sort;
import com.mcserver.discordbot.game.group.AskLimits;
import com.mcserver.discordbot.game.group.Clickable;
import com.mcserver.discordbot.game.group.GroupChat;
import com.mcserver.discordbot.game.group.GroupPvp;
import com.mcserver.discordbot.game.group.Privacy;
import com.mcserver.discordbot.game.group.PrivacyCommand;
import com.mcserver.discordbot.game.social.SocialModule;
import com.mcserver.discordbot.game.teleport.TeleportService;
import com.mcserver.discordbot.game.util.Confirm;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Names;
import com.mcserver.discordbot.game.util.Places;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.game.util.Toggles;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * The {@code clans} module: lasting groups with roles, homes, a bank, levels, private chat and leaderboards. Clans are
 * kept in memory on the main thread and written straight through; money only moves in the database. If a write fails
 * the stored state is loaded again, so memory and disk cannot drift apart.
 */
public final class ClansModule implements CommandExecutor, TabCompleter, Listener {

    public static final String ADMIN = "minecord.clans.admin";
    private static final long INVITE_MILLIS = 300_000;
    private static final long DECLINED_MILLIS = 3600_000;
    private static final int LOG_PAGE = 10;
    private static final List<String> MEMBER_SUBS = List.of("leave", "home", "homes", "chat", "bank", "deposit", "withdraw", "log");
    private static final List<String> OFFICER_SUBS = List.of("invite", "kick", "sethome", "delhome");
    private static final List<String> LEADER_SUBS = List.of("promote", "demote", "leader", "set", "tag", "describe", "disband");

    /** Told about every clan message sent in Minecraft; the Discord side passes it on. Main thread; must not block. */
    public interface Relay {
        void said(long clanId, String player, String text);
    }

    private record Kill(UUID killer, UUID victim) { }

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final SettingsService settings;
    private final ClanStore store;
    private final Privacy privacy;
    private final SocialModule social;
    private final TeleportService teleports;
    private final AuditLog audit;
    private final AskLimits<Long> invites = new AskLimits<>(INVITE_MILLIS, DECLINED_MILLIS);
    private final Confirm confirm = new Confirm();
    private final GroupChat chat;
    private final GroupPvp pvp;
    private final Map<Long, long[]> unsaved = new HashMap<>();
    private final Map<Kill, Long> kills = new HashMap<>();
    /** Players who are founding a clan and clans that are ending: nothing may join or leave them until that is stored. */
    private final Set<Object> busy = new HashSet<>();
    private volatile ClanBook book = new ClanBook();
    private boolean loaded;
    private final ClanMenus menus;
    private BukkitTask timer;
    private volatile Relay relay = (clan, player, text) -> { };

    public ClansModule(Plugin plugin, Database db, GameConfig config, SettingsService settings, ClanStore store, Privacy privacy, SocialModule social,
                       TeleportService teleports, AuditLog audit, GroupChat.Focus focus, BooleanSupplier otherChat) {
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.settings = settings;
        this.store = store;
        this.privacy = privacy;
        this.social = social;
        this.teleports = teleports;
        this.audit = audit;
        this.menus = new ClanMenus(this, settings, privacy);
        this.chat = new GroupChat(plugin, focus, "clan", social, otherChat, this::say);
        this.pvp = new GroupPvp("clan", (a, b) -> {
            Clan c = book.of(a.getUniqueId());
            return c != null && c == book.of(b.getUniqueId()) && !(c.is(Flag.FRIENDLY_FIRE) && settings.getBoolean("clans.friendly-fire"));
        });
    }

    public List<Listener> listeners() {
        return List.of(this, chat, pvp);
    }

    public void relay(Relay to) {
        this.relay = to;
    }

    public void start() {
        privacy.load();
        store.prune(now() - settings.getInt("clans.keep-days") * 86400, now() - settings.getInt("clans.log-days") * 86400);
        book = store.load();
        loaded = true;
        for (Player p : Bukkit.getOnlinePlayers()) rename(p);
        timer = Bukkit.getScheduler().runTaskTimer(plugin, this::flush, 1200, 1200);
    }

    public void stop() {
        if (timer != null) timer.cancel();
        timer = null;
        flush();
        loaded = false;
        book = new ClanBook();
        chat.stop();
        invites.clear();
        confirm.clear();
        kills.clear();
        busy.clear();
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    private void save(Runnable write) {
        Tasks.db(plugin, db, () -> {
            write.run();
            return true;
        }, ok -> {
            if (ok != null || !loaded) return;
            plugin.getLogger().warning("A clan change could not be saved; loading the stored clans again.");
            Tasks.db(plugin, db, store::load, fresh -> {
                if (fresh == null || !loaded) return;
                book = fresh;
                unsaved.forEach((id, add) -> {
                    Clan c = fresh.byId(id);
                    if (c != null) {
                        c.xp += add[0];
                        c.kills += add[1];
                    }
                });
            });
        });
    }

    private void log(Clan c, String actor, String action, String detail) {
        long at = now();
        db.async(() -> store.log(c.id, actor, action, detail, at));
    }

    /** The clan of a player, or null. */
    public Clan clanOf(UUID player) {
        return book.of(player);
    }

    /** What chat formats show for {@code {clan}}, or "". Any thread. */
    public String chatTag(UUID player) {
        return settings.getBoolean("clans.chat-tag") ? book.tagOf(player) : "";
    }

    ClanBook book() {
        return book;
    }

    /** Clans this player is invited to. */
    List<Clan> invitations(UUID player) {
        List<Clan> out = new ArrayList<>();
        for (long id : invites.openFor(player)) if (book.byId(id) != null) out.add(book.byId(id));
        return out;
    }

    /** The player said yes in a menu, so the command that follows does not ask again. */
    void confirmed(Player p, String action) {
        if (confirm.check(p.getUniqueId(), action)) confirm.check(p.getUniqueId(), action);
    }

    int level(Clan c) {
        return settings.getBoolean("clans.levels") ? ClanRules.level(c.xp, settings.getInt("clans.max-level")) : 1;
    }

    long room(Clan c) {
        return ClanRules.members(settings.getInt("clans.max-members"), settings.getInt("clans.members-per-level"), level(c));
    }

    private long homes(Clan c) {
        return ClanRules.homes(settings.getInt("clans.homes"), settings.getInt("clans.levels-per-home"), level(c));
    }

    String money(long cents) {
        return Money.format(cents, config.currencySymbol());
    }

    private static void tell(Clan c, String text) {
        for (Member m : c.members()) {
            Player to = Bukkit.getPlayer(m.uuid());
            if (to != null) Msg.info(to, text);
        }
    }

    // ---- chat

    private boolean say(Player from, String text) {
        Clan c = settings.getBoolean("clans.chat") ? book.of(from.getUniqueId()) : null;
        if (c == null) return false;
        chat.deliver(from.getUniqueId(), from.getName(), c.uuids(), "§3[" + c.tag + "] ", text);
        relay.said(c.id, from.getName(), text);
        return true;
    }

    /** A message a linked member wrote in the clan's Discord channel. Main thread. */
    public void fromDiscord(long clanId, UUID speaker, String name, String text) {
        Clan c = loaded && settings.getBoolean("clans.chat") ? book.byId(clanId) : null;
        if (c == null || c.member(speaker) == null) return;
        chat.deliver(speaker, name, c.uuids(), "§3[" + c.tag + "] §9[Discord] ", censor(text));
    }

    private String censor(String text) {
        boolean on = settings.isModuleEnabled("chatfilter") && settings.getBoolean("chatfilter.words");
        return on ? ChatFilterRules.censor(text, config.strings("chatfilter.blocked-words")) : text;
    }

    // ---- commands

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? sender instanceof Player && settings.getBoolean("clans.menu") ? "menu" : "info" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "list", "top" -> top(sender, args.length > 1 ? args[1] : "level");
            case "info", "who" -> info(sender, args.length > 1 ? args[1] : null);
            case "admin" -> admin(sender, args);
            case "help" -> help(sender);
            default -> {
                if (sender instanceof Player p) player(p, sub, args);
                else Msg.err(sender, "From the console: /clan top, info <clan> or admin.");
            }
        }
        return true;
    }

    private static void help(CommandSender to) {
        Msg.info(to, "/clan menu | create <name> [tag] | join <clan> | deny <clan> | info [clan] | top [level|members|kills|bank] | privacy");
        Msg.info(to, "Members: leave | chat [message] | home [name] | homes | bank | deposit <amount> | log [page]");
        Msg.info(to, "Officers: invite <player> | kick <member> | sethome [name] | delhome <name>");
        Msg.info(to, "Leader: promote, demote, leader <member> | set <open|friendlyfire|officerbank> <on|off> | tag <tag> | describe <text> | withdraw <amount> | disband");
    }

    private void player(Player p, String sub, String[] args) {
        String arg = args.length > 1 ? args[1] : "";
        Clan c = book.of(p.getUniqueId());
        if (busy.contains(p.getUniqueId()) || c != null && busy.contains(c.id)) {
            Msg.err(p, "One moment, your clan is being saved.");
            return;
        }
        switch (sub) {
            case "menu" -> menus.open(p);
            case "create" -> create(p, c, arg, args.length > 2 ? args[2] : null);
            case "join", "accept" -> join(p, c, arg);
            case "deny" -> deny(p, arg);
            case "privacy" -> PrivacyCommand.run(p, privacy, args, Privacy.Choice.CLAN_INVITES);
            default -> {
                boolean officer = OFFICER_SUBS.contains(sub);
                boolean leader = LEADER_SUBS.contains(sub);
                if (!officer && !leader && !MEMBER_SUBS.contains(sub)) {
                    help(p);
                    return;
                }
                if (c == null) {
                    Msg.err(p, "You are not in a clan. Start one with /clan create <name>.");
                    return;
                }
                Role role = c.member(p.getUniqueId()).role();
                if (leader && role != Role.LEADER) Msg.err(p, "Only the leader can do that.");
                else if (officer && !role.manages()) Msg.err(p, "Only the leader and officers can do that.");
                else if (leader) lead(p, c, sub, args);
                else if (officer) manage(p, c, role, sub, arg);
                else member(p, c, role, sub, args);
            }
        }
    }

    /** Why this name and tag cannot be used, or null. */
    private String problem(String name, String tag) {
        if (!ClanRules.validName(name)) return "A clan name is 3 to 16 letters, numbers, _ or -.";
        if (!ClanRules.validTag(tag)) return "A tag is 2 to 5 letters or numbers.";
        return censor(name).equals(name) && censor(tag).equals(tag) ? null : "That name is not allowed here.";
    }

    private static String taken(ClanStore.Status s, String name, String tag) {
        return s == ClanStore.Status.NAME_TAKEN ? "The name " + name + " is taken." : "The tag " + tag + " is taken. Choose one: /clan create <name> <tag>";
    }

    private void create(Player p, Clan current, String name, String wanted) {
        if (current != null) {
            Msg.err(p, "You are already in a clan.");
            return;
        }
        String tag = wanted != null ? wanted : ClanRules.defaultTag(name);
        String problem = name.isEmpty() ? "Usage: /clan create <name> [tag]" : problem(name, tag);
        if (problem != null) {
            Msg.err(p, problem);
            return;
        }
        long cents = settings.getInt("clans.create-cost") * 100;
        if (cents > 0 && !settings.isModuleEnabled("economy")) {
            Msg.err(p, "Starting a clan costs money, and the economy is off on this server.");
            return;
        }
        if (cents > 0 && !confirm.check(p.getUniqueId(), "create " + name + " " + tag)) {
            Msg.info(p, "Starting a clan costs " + money(cents) + ". Type it again within 30 seconds to pay.");
            return;
        }
        UUID uuid = p.getUniqueId();
        busy.add(uuid);
        Tasks.db(plugin, db, () -> store.create(name, tag, uuid, p.getName(), cents, now()), r -> {
            busy.remove(uuid);
            if (r == null) Msg.err(p, "Could not start the clan (database error). Nothing was taken.");
            else if (r.status() == ClanStore.Status.NO_MONEY) Msg.err(p, "You need " + money(cents) + ".");
            else if (r.status() == ClanStore.Status.IN_A_CLAN) Msg.err(p, "You are already in a clan.");
            else if (!r.ok()) Msg.err(p, taken(r.status(), name, tag));
            else if (loaded) {
                if (book.byId(r.value()) == null) book.put(book.add(new Clan(r.value(), name, tag)), new Member(uuid, p.getName(), Role.LEADER));
                Msg.ok(p, "You lead " + name + " [" + tag + "]. Invite players with /clan invite <player>.");
            }
        });
    }

    private void join(Player p, Clan current, String name) {
        Clan c = book.find(name);
        boolean invited = c != null && invites.isOpen(p.getUniqueId(), c.id);
        if (current != null) Msg.err(p, "You are already in a clan. Leave it first with /clan leave.");
        else if (c == null) Msg.err(p, name.isEmpty() ? "Usage: /clan join <clan>" : "No clan is called " + name + ".");
        else if (busy.contains(c.id)) Msg.err(p, "That clan is ending.");
        else if (!invited && !c.is(Flag.OPEN)) Msg.err(p, "You have no open invitation from " + c.name + ".");
        else if (c.members().size() >= room(c)) Msg.err(p, c.name + " is full.");
        else {
            invites.take(p.getUniqueId(), c.id);
            Member m = new Member(p.getUniqueId(), p.getName(), Role.MEMBER);
            book.put(c, m);
            save(() -> store.member(c.id, m, now()));
            log(c, p.getName(), "join", "");
            tell(c, p.getName() + " joined the clan.");
        }
    }

    private void deny(Player p, String name) {
        Clan c = book.find(name);
        if (c == null || !invites.isOpen(p.getUniqueId(), c.id)) {
            Msg.err(p, "You have no open invitation from that clan.");
            return;
        }
        invites.decline(p.getUniqueId(), c.id);
        Msg.ok(p, "Declined.");
    }

    private void member(Player p, Clan c, Role role, String sub, String[] args) {
        String arg = args.length > 1 ? args[1] : "";
        switch (sub) {
            case "leave" -> {
                if (role == Role.LEADER) {
                    Msg.err(p, "Hand the clan over first (/clan leader <member>), or end it with /clan disband.");
                    return;
                }
                tell(c, p.getName() + " left the clan.");
                remove(c, p.getUniqueId());
                log(c, p.getName(), "leave", "");
            }
            case "chat" -> {
                if (!Toggles.on(settings, p, "clans.chat", "Clan chat")) return;
                String text = Lookup.rest(args, 1);
                if (!text.isEmpty()) chat.say(p, text);
                else Msg.ok(p, chat.toggle(p) ? "You now talk to your clan. /clan chat again to stop." : "You talk in public chat again.");
            }
            case "homes" -> Msg.info(p, c.homes.isEmpty() ? "Your clan has no home. An officer sets one with /clan sethome." : "Clan homes: " + String.join(", ", c.homes.keySet()) + " (" + c.homes.size() + " of " + homes(c) + ")");
            case "home" -> home(p, c, arg);
            case "log" -> showLog(p, c, arg);
            default -> bank(p, c, role, sub, arg);
        }
    }

    private void remove(Clan c, UUID uuid) {
        book.remove(c, uuid);
        save(() -> store.leave(uuid));
    }

    private void home(Player p, Clan c, String arg) {
        if (settings.getInt("clans.homes") == 0) {
            Msg.err(p, "Clan homes are off on this server.");
            return;
        }
        String name = !arg.isEmpty() ? arg.toLowerCase(Locale.ROOT) : c.homes.size() == 1 ? c.homes.keySet().iterator().next() : "home";
        SavedLocation saved = Places.read(c.homes.get(name));
        Location at = saved == null ? null : saved.toLocation();
        if (saved == null) Msg.err(p, c.homes.isEmpty() ? "Your clan has no home. An officer sets one with /clan sethome." : "Clan homes: " + String.join(", ", c.homes.keySet()));
        else if (at == null) Msg.err(p, "That home's world is not loaded.");
        else teleports.teleport(p, at, "home", c.name + "'s " + name, true, null);
    }

    private void bank(Player p, Clan c, Role role, String sub, String arg) {
        if (!Toggles.on(settings, p, "clans.bank", "The clan bank")) return;
        if (!settings.isModuleEnabled("economy")) {
            Msg.err(p, "The clan bank needs the economy, which is off on this server.");
            return;
        }
        if (sub.equals("bank")) {
            Msg.info(p, "Clan bank: §a" + money(c.bank) + "§7. /clan deposit <amount>" + (mayWithdraw(c, role) ? " | /clan withdraw <amount>" : ""));
            return;
        }
        OptionalLong amount = Money.parse(arg);
        boolean in = sub.equals("deposit");
        if (!in && !mayWithdraw(c, role)) Msg.err(p, "Only the leader" + (c.is(Flag.OFFICER_BANK) ? " and officers" : "") + " can take money out.");
        else if (amount.isEmpty()) Msg.err(p, "Usage: /clan " + sub + " <amount>");
        else {
            long cents = amount.getAsLong();
            long id = c.id;
            UUID uuid = p.getUniqueId();
            String name = p.getName();
            Tasks.db(plugin, db, () -> in ? store.deposit(id, uuid, name, cents, now()) : store.withdraw(id, uuid, name, cents, now()), r -> {
                if (r == null) {
                    Msg.err(p, "The bank could not be reached (database error). Nothing changed.");
                    return;
                }
                switch (r.status()) {
                    case OK -> {
                        Clan live = book.byId(id);
                        if (live != null) {
                            live.bank = r.value();
                            tell(live, name + (in ? " put " : " took ") + money(cents) + (in ? " into" : " out of") + " the clan bank. It holds " + money(r.value()) + ".");
                        }
                    }
                    case NO_MONEY -> Msg.err(p, in ? "You don't have that much." : "The bank only holds " + money(r.value()) + ".");
                    case FULL -> Msg.err(p, in ? "The bank cannot hold more." : "Your wallet cannot hold that much.");
                    default -> Msg.err(p, "You can't do that any more.");
                }
            });
        }
    }

    static boolean mayWithdraw(Clan c, Role role) {
        return role == Role.LEADER || role == Role.OFFICER && c.is(Flag.OFFICER_BANK);
    }

    private void manage(Player p, Clan c, Role role, String sub, String arg) {
        switch (sub) {
            case "invite" -> {
                Player to = Bukkit.getPlayerExact(arg);
                if (to == null || !p.canSee(to) || to == p) Msg.err(p, "Usage: /clan invite <online player>");
                else if (book.of(to.getUniqueId()) != null) Msg.err(p, to.getName() + " is already in a clan.");
                else if (c.members().size() >= room(c)) Msg.err(p, "Your clan is full (" + room(c) + ").");
                else if (!privacy.allows(to.getUniqueId(), Privacy.Choice.CLAN_INVITES, p.getUniqueId()) || social.ignores(to.getUniqueId(), p.getUniqueId())) {
                    Msg.err(p, to.getName() + " does not take clan invitations from you.");
                } else {
                    String no = AskLimits.refusal(invites.offer(p.getUniqueId(), to.getUniqueId(), c.id), to.getName());
                    if (no != null) {
                        Msg.err(p, no);
                        return;
                    }
                    log(c, p.getName(), "invite", to.getName());
                    Msg.ok(p, "Invited " + to.getName() + ". The invitation lasts 5 minutes.");
                    Msg.info(to, p.getName() + " invites you to the clan " + c.name + ".");
                    Clickable.answer(to, "/clan join " + c.name, "/clan deny " + c.name);
                }
            }
            case "kick" -> {
                Member m = c.member(arg);
                if (m == null || m.uuid().equals(p.getUniqueId())) Msg.err(p, "Usage: /clan kick <member>");
                else if (m.role().compareTo(role) >= 0) Msg.err(p, "You can only kick members below your role.");
                else {
                    remove(c, m.uuid());
                    log(c, p.getName(), "kick", m.name());
                    tell(c, m.name() + " was kicked by " + p.getName() + ".");
                    Player gone = Bukkit.getPlayer(m.uuid());
                    if (gone != null) Msg.info(gone, "You were kicked from " + c.name + ".");
                }
            }
            case "sethome" -> {
                String name = arg.isEmpty() ? "home" : arg.toLowerCase(Locale.ROOT);
                if (homes(c) == 0) Msg.err(p, "Clan homes are off on this server.");
                else if (!Names.isValid(name)) Msg.err(p, "Usage: /clan sethome [name]");
                else if (!c.homes.containsKey(name) && c.homes.size() >= homes(c)) Msg.err(p, "Your clan may have " + homes(c) + " home" + (homes(c) == 1 ? "" : "s") + ". Remove one with /clan delhome <name>.");
                else {
                    String place = Places.write(SavedLocation.of(p.getLocation()));
                    c.homes.put(name, place);
                    save(() -> store.home(c.id, name, place));
                    log(c, p.getName(), "sethome", name);
                    Msg.ok(p, "Clan home " + name + " set.");
                }
            }
            default -> {
                String name = arg.toLowerCase(Locale.ROOT);
                if (c.homes.remove(name) == null) Msg.err(p, "Usage: /clan delhome <" + String.join("|", c.homes.keySet()) + ">");
                else {
                    save(() -> store.dropHome(c.id, name));
                    log(c, p.getName(), "delhome", name);
                    Msg.ok(p, "Clan home " + name + " removed.");
                }
            }
        }
    }

    private void lead(Player p, Clan c, String sub, String[] args) {
        String arg = args.length > 1 ? args[1] : "";
        switch (sub) {
            case "disband" -> {
                if (!confirm.check(p.getUniqueId(), "disband " + c.id)) {
                    Msg.info(p, "This ends " + c.name + " for its " + c.members().size() + " members." + (c.bank > 0 ? " The bank (" + money(c.bank) + ") goes to you." : "")
                            + " Type it again within 30 seconds to confirm.");
                    return;
                }
                disband(p, c);
            }
            case "set" -> set(p, c, arg, args.length > 2 ? args[2] : "");
            case "tag" -> rename(p, c, c.name, arg, false);
            case "describe" -> {
                String text = censor(Lookup.rest(args, 1).replace('§', ' '));
                if (text.length() > ClanRules.MAX_DESCRIPTION) Msg.err(p, "At most " + ClanRules.MAX_DESCRIPTION + " characters.");
                else {
                    c.description = text;
                    saveLook(c);
                    log(c, p.getName(), "describe", text);
                    Msg.ok(p, text.isEmpty() ? "Description removed." : "Description set.");
                }
            }
            default -> {
                Member m = c.member(arg);
                if (m == null || m.uuid().equals(p.getUniqueId())) Msg.err(p, "Usage: /clan " + sub + " <member>");
                else if (sub.equals("leader")) {
                    if (!confirm.check(p.getUniqueId(), "leader " + m.uuid())) {
                        Msg.info(p, m.name() + " will lead " + c.name + " and you become an officer. Type it again within 30 seconds to confirm.");
                        return;
                    }
                    transfer(c, m, p.getName());
                } else {
                    Role role = sub.equals("promote") ? Role.OFFICER : Role.MEMBER;
                    if (m.role() == role) {
                        Msg.info(p, m.name() + " already is " + (role == Role.OFFICER ? "an officer." : "a member."));
                        return;
                    }
                    Member changed = new Member(m.uuid(), m.name(), role);
                    book.put(c, changed);
                    save(() -> store.member(c.id, changed, now()));
                    log(c, p.getName(), sub, m.name());
                    tell(c, m.name() + " is now " + (role == Role.OFFICER ? "an officer." : "a member."));
                }
            }
        }
    }

    private void set(Player p, Clan c, String key, String value) {
        Flag flag = Flag.find(key);
        Boolean on = value.equalsIgnoreCase("on") ? Boolean.TRUE : value.equalsIgnoreCase("off") ? Boolean.FALSE : null;
        if (flag == null || on == null) {
            for (Flag f : Flag.values()) Msg.info(p, "/clan set " + f.key() + " on|off: " + f.meaning() + " (now " + (c.is(f) ? "on" : "off") + ")");
            return;
        }
        if (flag == Flag.FRIENDLY_FIRE && on && !Toggles.on(settings, p, "clans.friendly-fire", "Friendly fire")) return;
        if (on) c.flags.add(flag);
        else c.flags.remove(flag);
        saveLook(c);
        log(c, p.getName(), "set", flag.key() + " " + value.toLowerCase(Locale.ROOT));
        tell(c, p.getName() + " set " + flag.key() + " to " + value.toLowerCase(Locale.ROOT) + " (" + flag.meaning() + ").");
    }

    private void saveLook(Clan c) {
        String description = c.description;
        String flags = ClanStore.flags(c);
        save(() -> store.describe(c.id, description, flags));
    }

    private void transfer(Clan c, Member next, String actor) {
        Member was = c.leader();
        Member old = was == null ? null : new Member(was.uuid(), was.name(), Role.OFFICER);
        Member leader = new Member(next.uuid(), next.name(), Role.LEADER);
        if (old != null) book.put(c, old);
        book.put(c, leader);
        save(() -> store.transfer(c.id, old, leader, now()));
        log(c, actor, "leader", next.name());
        tell(c, next.name() + " now leads " + c.name + ".");
    }

    private void rename(CommandSender by, Clan c, String name, String tag, boolean staff) {
        String problem = problem(name, tag);
        if (problem != null) {
            Msg.err(by, problem);
            return;
        }
        Tasks.db(plugin, db, () -> store.rename(c.id, name, tag), r -> {
            Clan live = book.byId(c.id);
            if (r == null || r.status() == ClanStore.Status.GONE || live == null) Msg.err(by, "Could not change it.");
            else if (!r.ok()) Msg.err(by, r.status() == ClanStore.Status.NAME_TAKEN ? "The name " + name + " is taken." : "The tag " + tag + " is taken.");
            else {
                String before = live.name + " [" + live.tag + "]";
                live.name = name;
                live.tag = tag;
                log(live, by.getName(), "rename", before + " to " + name + " [" + tag + "]");
                if (staff) audit.record(by.getName(), "clan-rename", before, name + " [" + tag + "]");
                tell(live, "Your clan is now " + name + " [" + tag + "].");
                Msg.ok(by, "Changed to " + name + " [" + tag + "].");
            }
        });
    }

    private void disband(CommandSender by, Clan c) {
        busy.add(c.id);
        flush(); // what was earned is kept with the clan, in case staff bring it back
        Tasks.db(plugin, db, () -> store.disband(c.id, by.getName(), now()), r -> {
            busy.remove(c.id);
            if (r == null) Msg.err(by, "Could not end the clan (database error). Nothing changed.");
            else if (!r.ok()) Msg.err(by, "The bank holds " + money(r.value()) + ", more than the leader's wallet can take. Empty it first.");
            else {
                Clan live = book.byId(c.id);
                if (live != null) {
                    tell(live, live.name + " was disbanded." );
                    book.disband(live);
                }
                Msg.ok(by, c.name + " has ended." + (r.value() > 0 ? " Its bank, " + money(r.value()) + ", went to the leader." : "")
                        + " Staff can bring it back for " + settings.getInt("clans.keep-days") + " days.");
            }
        });
    }

    // ---- looking

    private void top(CommandSender to, String by) {
        Sort sort;
        try {
            sort = Sort.valueOf(by.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            Msg.err(to, "Usage: /clan top [level|members|kills|bank]");
            return;
        }
        List<Clan> all = book.ranked(sort);
        if (all.isEmpty()) {
            Msg.info(to, "There are no clans yet.");
            return;
        }
        Msg.info(to, "Clans by " + sort.name().toLowerCase(Locale.ROOT));
        int n = 0;
        for (Clan c : all) {
            if (++n > 10) break;
            String score = switch (sort) {
                case LEVEL -> "level " + level(c) + ", " + c.xp + " XP";
                case MEMBERS -> c.members().size() + " members";
                case KILLS -> c.kills + " kills";
                case BANK -> money(c.bank);
            };
            Msg.raw(to, "§7" + n + ". §3[" + c.tag + "] §f" + c.name + " §7- " + score);
        }
        if (all.size() > 10) Msg.raw(to, "§7and " + (all.size() - 10) + " more");
    }

    private void info(CommandSender to, String name) {
        Clan mine = to instanceof Player p ? book.of(p.getUniqueId()) : null;
        Clan c = name == null ? mine : book.find(name);
        if (c == null) {
            if (name != null) Msg.err(to, "No clan is called " + name + ".");
            else help(to);
            return;
        }
        int level = level(c);
        Msg.raw(to, "§3[" + c.tag + "] §f" + c.name + (c.description.isEmpty() ? "" : " §7- " + c.description));
        if (settings.getBoolean("clans.levels")) {
            Msg.raw(to, "§7Level §f" + level + "§7, " + c.xp + " XP" + (level < settings.getInt("clans.max-level") ? " (next at " + ClanRules.startOf(level + 1) + ")" : "") + ", " + c.kills + " kills");
        }
        List<String> members = new ArrayList<>();
        for (Member m : c.members()) {
            Player on = c == mine ? Bukkit.getPlayer(m.uuid()) : null;
            boolean seen = on != null && to instanceof Player p && p.canSee(on);
            members.add((m.role() == Role.LEADER ? "§6" : m.role() == Role.OFFICER ? "§e" : "§f") + m.name() + (seen ? " §a(online)" : ""));
        }
        Msg.raw(to, "§7Members (" + members.size() + " of " + room(c) + "): " + String.join("§7, ", members));
        if (c == mine && settings.getBoolean("clans.bank")) Msg.raw(to, "§7Bank: §a" + money(c.bank));
        if (c.is(Flag.OPEN)) Msg.raw(to, "§7Anyone can join: /clan join " + c.name);
    }

    private void showLog(CommandSender to, Clan c, String arg) {
        int page;
        try {
            page = arg.isEmpty() ? 1 : Math.max(1, Math.min(1000, Integer.parseInt(arg)));
        } catch (NumberFormatException e) {
            page = 1;
        }
        int shown = page;
        Tasks.db(plugin, db, () -> store.log(c.id, LOG_PAGE, (shown - 1) * LOG_PAGE), rows -> {
            if (rows == null || rows.isEmpty()) {
                Msg.info(to, rows == null ? "Could not read the log." : "Nothing on page " + shown + ".");
                return;
            }
            Msg.info(to, "What happened in " + c.name + ", page " + shown);
            for (ClanStore.LogRow r : rows) {
                Msg.raw(to, "§8" + Durations.format(Math.max(1, now() - r.at())) + " ago §f" + r.actor() + " §7" + r.action() + (r.detail().isEmpty() ? "" : " " + r.detail()));
            }
        });
    }

    // ---- progression

    /** Kills of monsters and of players from outside the clan give XP. The same victim counts again only after a while. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent e) {
        Player killer = e.getEntity().getKiller();
        Clan c = killer == null || !settings.getBoolean("clans.levels") ? null : book.of(killer.getUniqueId());
        if (c == null) return;
        if (e.getEntity() instanceof Player victim) {
            if (victim == killer || book.of(victim.getUniqueId()) == c) return;
            long at = System.currentTimeMillis();
            long wait = settings.getInt("clans.repeat-minutes") * 60_000;
            kills.values().removeIf(t -> at - t >= wait);
            if (kills.putIfAbsent(new Kill(killer.getUniqueId(), victim.getUniqueId()), at) != null) return;
            earn(c, settings.getInt("clans.xp-player-kill"), 1);
        } else if (e.getEntity() instanceof Enemy && e.getEntity().getEntitySpawnReason() != CreatureSpawnEvent.SpawnReason.SPAWNER) {
            earn(c, settings.getInt("clans.xp-monster-kill"), 0);
        }
    }

    private void earn(Clan c, long xp, long kill) {
        if (xp == 0 && kill == 0) return;
        int before = level(c);
        c.xp += xp;
        c.kills += kill;
        long[] add = unsaved.computeIfAbsent(c.id, k -> new long[2]);
        add[0] += xp;
        add[1] += kill;
        int after = level(c);
        if (after > before) {
            tell(c, "§6" + c.name + " reached level " + after + "!§7 Room for " + room(c) + " members" + (homes(c) > 0 ? " and " + homes(c) + " home" + (homes(c) == 1 ? "" : "s") : "") + ".");
            log(c, "clan", "level", String.valueOf(after));
        }
    }

    /** Kill XP is collected and written once a minute, not on every kill. */
    private void flush() {
        unsaved.forEach((id, add) -> db.async(() -> store.progress(id, add[0], add[1])));
        unsaved.clear();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        rename(e.getPlayer());
    }

    /** Keeps the member list right when a player changed their name. */
    private void rename(Player p) {
        Clan c = book.of(p.getUniqueId());
        Member m = c == null ? null : c.member(p.getUniqueId());
        if (m == null || m.name().equals(p.getName())) return;
        Member now = new Member(m.uuid(), p.getName(), m.role());
        book.put(c, now);
        save(() -> store.member(c.id, now, now()));
    }

    // ---- staff

    private void admin(CommandSender sender, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            Msg.err(sender, "You don't have permission.");
            return;
        }
        String sub = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        String name = args.length > 2 ? args[2] : "";
        String arg = args.length > 3 ? args[3] : "";
        if (sub.equals("restore") && !name.isEmpty()) {
            restore(sender, name);
            return;
        }
        Clan c = book.find(name);
        if (!List.of("disband", "leader", "rename", "log").contains(sub)) {
            Msg.info(sender, "/clan admin disband <clan> | restore <name> | leader <clan> <member> | rename <clan> <name> [tag] | log <clan> [page]");
            return;
        }
        if (c == null || busy.contains(c.id)) {
            Msg.err(sender, name.isEmpty() ? "Name a clan." : "No clan is called " + name + ".");
            return;
        }
        switch (sub) {
            case "disband" -> {
                if (!confirm.check(sender.getName(), "disband " + c.id)) {
                    Msg.info(sender, "This ends " + c.name + " for its " + c.members().size() + " members. Type it again within 30 seconds to confirm.");
                    return;
                }
                audit.record(sender.getName(), "clan-disband", c.name, "");
                disband(sender, c);
            }
            case "leader" -> {
                Member m = c.member(arg);
                if (m == null) Msg.err(sender, "Usage: /clan admin leader <clan> <member>");
                else if (m.role() == Role.LEADER) Msg.info(sender, m.name() + " already leads it.");
                else {
                    audit.record(sender.getName(), "clan-leader", c.name, m.name());
                    transfer(c, m, sender.getName());
                    Msg.ok(sender, m.name() + " now leads " + c.name + ".");
                }
            }
            case "rename" -> rename(sender, c, arg, args.length > 4 ? args[4] : c.tag, true);
            default -> showLog(sender, c, arg);
        }
    }

    private void restore(CommandSender sender, String name) {
        Tasks.db(plugin, db, () -> {
            ClanStore.Result r = store.restore(name, sender.getName(), now());
            return new Object[]{r, r.ok() ? store.load() : null};
        }, out -> {
            ClanStore.Result r = out == null ? null : (ClanStore.Result) out[0];
            if (r == null) Msg.err(sender, "Could not restore it (database error).");
            else if (r.status() == ClanStore.Status.GONE) Msg.err(sender, "No disbanded clan called " + name + " is kept.");
            else if (r.status() == ClanStore.Status.IN_A_CLAN) Msg.err(sender, "All its members are in other clans now.");
            else if (!r.ok()) Msg.err(sender, "Its name or tag is used by another clan now. Rename that one first.");
            else if (loaded) {
                Clan c = ((ClanBook) out[1]).byId(r.value());
                List<Member> back = new ArrayList<>(c.members());
                back.forEach(m -> ((ClanBook) out[1]).remove(c, m.uuid()));
                book.add(c);
                for (Member m : back) if (book.of(m.uuid()) == null) book.put(c, m);
                audit.record(sender.getName(), "clan-restore", c.name, "");
                Msg.ok(sender, c.name + " is back with " + c.members().size() + " members. Its bank is empty.");
                tell(c, c.name + " was brought back.");
            }
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        boolean admin = sender.hasPermission(ADMIN);
        Clan mine = sender instanceof Player p ? book.of(p.getUniqueId()) : null;
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 1) {
            out.addAll(List.of("menu", "info", "top", "help", "privacy"));
            if (mine == null) out.addAll(List.of("create", "join", "deny"));
            else {
                Role role = mine.member(((Player) sender).getUniqueId()).role();
                out.addAll(MEMBER_SUBS);
                if (role.manages()) out.addAll(OFFICER_SUBS);
                if (role == Role.LEADER) out.addAll(LEADER_SUBS);
            }
            if (admin) out.add("admin");
        } else if (sub.equals("privacy")) {
            out.addAll(PrivacyCommand.complete(args, Privacy.Choice.CLAN_INVITES));
        } else if (sub.equals("admin")) {
            if (!admin) return List.of();
            if (args.length == 2) out.addAll(List.of("disband", "restore", "leader", "rename", "log"));
            else if (args.length == 3 && !args[1].equalsIgnoreCase("restore")) names(out);
            else if (args.length == 4 && args[1].equalsIgnoreCase("leader") && book.find(args[2]) != null) for (Member m : book.find(args[2]).members()) out.add(m.name());
        } else if (args.length == 2) {
            switch (sub) {
                case "info", "who", "join", "accept", "deny" -> names(out);
                case "top", "list" -> { for (Sort s : Sort.values()) out.add(s.name().toLowerCase(Locale.ROOT)); }
                case "invite" -> { if (sender instanceof Player p) out.addAll(Lookup.visibleTo(p)); }
                case "kick", "promote", "demote", "leader" -> { if (mine != null) for (Member m : mine.members()) out.add(m.name()); }
                case "home", "delhome", "sethome" -> { if (mine != null) out.addAll(mine.homes.keySet()); }
                case "set" -> { for (Flag f : Flag.values()) out.add(f.key()); }
                default -> { }
            }
        } else if (args.length == 3 && sub.equals("set")) out.addAll(List.of("on", "off"));
        return Lookup.matching(out, args);
    }

    private void names(List<String> out) {
        for (Clan c : book.all()) out.add(c.name);
    }
}
