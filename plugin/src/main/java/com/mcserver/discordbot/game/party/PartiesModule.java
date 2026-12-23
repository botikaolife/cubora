package com.mcserver.discordbot.game.party;

import com.mcserver.discordbot.game.group.AskLimits;
import com.mcserver.discordbot.game.group.Clickable;
import com.mcserver.discordbot.game.group.GroupChat;
import com.mcserver.discordbot.game.group.GroupPvp;
import com.mcserver.discordbot.game.group.Privacy;
import com.mcserver.discordbot.game.group.PrivacyCommand;
import com.mcserver.discordbot.game.party.PartyBook.Party;
import com.mcserver.discordbot.game.social.SocialModule;
import com.mcserver.discordbot.game.teleport.TeleportService;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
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
import org.bukkit.scheduler.BukkitTask;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * The {@code parties} module: a small group for playing together now, with its own chat, no friendly fire and a way
 * for the leader to call everyone over. Parties live in memory: they survive switching the module off and on, and a
 * short disconnect, but not a server restart. Main thread only.
 */
public final class PartiesModule implements CommandExecutor, TabCompleter, Listener {

    private static final long INVITE_MILLIS = 120_000;
    private static final long DECLINED_MILLIS = 600_000;
    private static final long CALL_MILLIS = 60_000;
    /** How long the leader waits before calling everyone again. */
    private static final long CALL_WAIT_MILLIS = 30_000;

    private final Plugin plugin;
    private final SettingsService settings;
    private final Privacy privacy;
    private final SocialModule social;
    private final TeleportService teleports;
    private final PartyBook book = new PartyBook();
    private final AskLimits<Long> invites = new AskLimits<>(INVITE_MILLIS, DECLINED_MILLIS);
    /** When each party's leader last called everyone over. */
    private final Map<Long, Long> calls = new HashMap<>();
    private final GroupChat chat;
    private final GroupPvp pvp;
    private final PartyMenus menus;
    private BukkitTask timer;

    public PartiesModule(Plugin plugin, SettingsService settings, Privacy privacy, SocialModule social, TeleportService teleports,
                         GroupChat.Focus focus, BooleanSupplier otherChat) {
        this.plugin = plugin;
        this.settings = settings;
        this.privacy = privacy;
        this.social = social;
        this.teleports = teleports;
        this.menus = new PartyMenus(this, settings, privacy);
        this.chat = new GroupChat(plugin, focus, "party", social, otherChat, this::say);
        this.pvp = new GroupPvp("party", (a, b) -> !settings.getBoolean("parties.friendly-fire") && book.together(a.getUniqueId(), b.getUniqueId()));
    }

    /** The party of a player, or null. */
    public PartyBook.Party of(UUID player) {
        return book.of(player);
    }

    /** Parties this player is invited to. */
    List<Party> invitations(UUID player) {
        List<Party> out = new ArrayList<>();
        for (long id : invites.openFor(player)) if (book.byId(id) != null) out.add(book.byId(id));
        return out;
    }

    public List<Listener> listeners() {
        return List.of(this, chat, pvp);
    }

    public void start() {
        privacy.load();
        // Who came and went while the module was off.
        book.recheck(u -> Bukkit.getPlayer(u) != null, now());
        timer = Bukkit.getScheduler().runTaskTimer(plugin, this::sweep, 600, 600);
    }

    public void stop() {
        if (timer != null) timer.cancel();
        timer = null;
        chat.stop();
        invites.clear();
        calls.clear();
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    private void sweep() {
        for (PartyBook.Seat s : book.overdue(now(), settings.getInt("parties.offline-minutes") * 60)) {
            leave(s.party(), s.uuid(), s.name() + " was offline too long and left the party.");
        }
    }

    private void leave(Party party, UUID uuid, String text) {
        UUID before = party.leader();
        tell(party, text);
        book.remove(party, uuid);
        if (party.members().isEmpty()) calls.remove(party.id);
        else if (!before.equals(party.leader())) tell(party, party.members().get(party.leader()) + " leads the party now.");
    }

    private static void tell(Party party, String text) {
        for (UUID u : party.members().keySet()) {
            Player to = Bukkit.getPlayer(u);
            if (to != null) Msg.info(to, text);
        }
    }

    private boolean say(Player from, String text) {
        Party party = settings.getBoolean("parties.chat") ? book.of(from.getUniqueId()) : null;
        if (party == null) return false;
        chat.deliver(from.getUniqueId(), from.getName(), party.members().keySet(), "§d[Party] ", text);
        return true;
    }

    // ---- commands

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            Msg.err(sender, "Only players can be in a party.");
            return true;
        }
        UUID me = p.getUniqueId();
        Party party = book.of(me);
        String sub = args.length == 0 ? settings.getBoolean("parties.menu") ? "menu" : "info" : args[0].toLowerCase(Locale.ROOT);
        String arg = args.length > 1 ? args[1] : "";
        switch (sub) {
            case "create" -> {
                if (party != null) Msg.err(p, "You are already in a party.");
                else {
                    book.create(me, p.getName());
                    Msg.ok(p, "Party started. Invite players with /party invite <player>.");
                }
            }
            case "menu" -> menus.open(p);
            case "invite" -> invite(p, party, arg);
            case "join", "accept" -> join(p, party, arg);
            case "deny" -> deny(p, arg);
            case "privacy" -> PrivacyCommand.run(p, privacy, args, Privacy.Choice.PARTY_INVITES);
            case "leave", "info", "chat", "kick", "leader", "disband", "tp", "summon", "come" -> {
                if (party == null) Msg.err(p, "You are not in a party. Start one with /party invite <player>.");
                else member(p, party, sub, arg, Lookup.rest(args, 1));
            }
            default -> Msg.info(p, "/party menu | invite <player> | join <player> | deny <player> | leave | info | chat [message] | tp <member> | summon | come | kick <member> | leader <member> | disband | privacy");
        }
        return true;
    }

    private void invite(Player p, Party party, String name) {
        Player to = Bukkit.getPlayerExact(name);
        if (to == null || !p.canSee(to) || to == p) Msg.err(p, "Usage: /party invite <online player>");
        else if (party != null && !party.leads(p.getUniqueId())) Msg.err(p, "Only the party leader can invite.");
        else if (book.of(to.getUniqueId()) != null) Msg.err(p, to.getName() + " is already in a party.");
        else if (party != null && party.members().size() >= settings.getInt("parties.max-members")) Msg.err(p, "Your party is full.");
        else if (!privacy.allows(to.getUniqueId(), Privacy.Choice.PARTY_INVITES, p.getUniqueId()) || social.ignores(to.getUniqueId(), p.getUniqueId())) {
            Msg.err(p, to.getName() + " does not take party invitations from you.");
        } else {
            Party in = party != null ? party : book.create(p.getUniqueId(), p.getName());
            String no = AskLimits.refusal(invites.offer(p.getUniqueId(), to.getUniqueId(), in.id), to.getName());
            if (no != null) {
                if (party == null) book.disband(in); // nobody was asked, so no party was started
                Msg.err(p, no);
                return;
            }
            Msg.ok(p, "Invited " + to.getName() + ". The invitation lasts 2 minutes.");
            Msg.info(to, p.getName() + " invites you to a party.");
            Clickable.answer(to, "/party join " + p.getName(), "/party deny " + p.getName());
        }
    }

    /** The party with an open invitation that this player leads or is in; no name works when there is just one. */
    private Party invited(Player p, String name) {
        List<Party> open = new ArrayList<>();
        for (long id : invites.openFor(p.getUniqueId())) {
            Party party = book.byId(id);
            if (party != null && (name.isEmpty() || party.named(name) != null)) open.add(party);
        }
        if (open.size() == 1) return open.get(0);
        Msg.err(p, open.isEmpty() ? "You have no open party invitation" + (name.isEmpty() ? "." : " from " + name + ".") : "Say whose: /party join <player>");
        return null;
    }

    private void join(Player p, Party current, String name) {
        if (current != null) {
            Msg.err(p, "You are already in a party. Leave it first with /party leave.");
            return;
        }
        Party party = invited(p, name);
        if (party == null) return;
        if (party.members().size() >= settings.getInt("parties.max-members")) Msg.err(p, "That party is full.");
        else if (invites.take(p.getUniqueId(), party.id)) {
            book.join(party, p.getUniqueId(), p.getName());
            tell(party, p.getName() + " joined the party.");
        }
    }

    private void deny(Player p, String name) {
        Party party = invited(p, name);
        if (party == null) return;
        invites.decline(p.getUniqueId(), party.id);
        Msg.ok(p, "Declined.");
    }

    private void member(Player p, Party party, String sub, String arg, String rest) {
        UUID me = p.getUniqueId();
        switch (sub) {
            case "leave" -> leave(party, me, p.getName() + " left the party.");
            case "info" -> info(p, party);
            case "chat" -> {
                if (!Toggles.on(settings, p, "parties.chat", "Party chat")) return;
                if (!rest.isEmpty()) chat.say(p, rest);
                else Msg.ok(p, chat.toggle(p) ? "You now talk to your party. /party chat again to stop." : "You talk in public chat again.");
            }
            case "tp" -> tp(p, party, arg);
            case "come" -> come(p, party);
            default -> {
                if (!party.leads(me)) Msg.err(p, "Only the party leader can do that.");
                else lead(p, party, sub, arg);
            }
        }
    }

    private void lead(Player p, Party party, String sub, String arg) {
        switch (sub) {
            case "summon" -> {
                if (!Toggles.on(settings, p, "parties.teleport", "Teleporting in a party")) return;
                Long last = calls.get(party.id);
                long at = System.currentTimeMillis();
                if (last != null && at - last < CALL_WAIT_MILLIS) {
                    Msg.err(p, "You called everyone a moment ago.");
                    return;
                }
                calls.put(party.id, at);
                Msg.ok(p, "Asked your party to come. They have a minute.");
                for (UUID u : party.members().keySet()) {
                    Player to = Bukkit.getPlayer(u);
                    if (to != null && to != p) Msg.info(to, p.getName() + " calls the party over. Type /party come within a minute to teleport.");
                }
            }
            case "disband" -> {
                tell(party, "The party was disbanded.");
                calls.remove(party.id);
                book.disband(party);
            }
            default -> {
                UUID who = party.named(arg);
                if (who == null || who.equals(p.getUniqueId())) Msg.err(p, "Usage: /party " + sub + " <member>");
                else if (sub.equals("kick")) {
                    String name = party.members().get(who);
                    leave(party, who, name + " was removed from the party.");
                } else {
                    book.lead(party, who);
                    tell(party, party.members().get(who) + " leads the party now.");
                }
            }
        }
    }

    private void tp(Player p, Party party, String name) {
        if (!Toggles.on(settings, p, "parties.teleport", "Teleporting in a party")) return;
        UUID who = party.named(name);
        Player to = who == null || who.equals(p.getUniqueId()) ? null : Bukkit.getPlayer(who);
        if (to == null) Msg.err(p, "Usage: /party tp <member who is online>");
        else if (to.isDead()) Msg.err(p, to.getName() + " is dead right now.");
        else {
            teleports.teleport(p, to.getLocation(), "tpa", to.getName(), false, null);
            Msg.info(to, p.getName() + " from your party is teleporting to you.");
        }
    }

    private void come(Player p, Party party) {
        if (!Toggles.on(settings, p, "parties.teleport", "Teleporting in a party")) return;
        Long at = calls.get(party.id);
        Player leader = Bukkit.getPlayer(party.leader());
        if (at == null || System.currentTimeMillis() - at > CALL_MILLIS || leader == null || leader == p) Msg.err(p, "Your leader has not called the party over.");
        // The leader's spot is checked: a call from midair over lava must not drag the party along.
        else teleports.teleport(p, leader.getLocation(), "tpa", leader.getName(), true, null);
    }

    private void info(Player p, Party party) {
        List<String> names = new ArrayList<>();
        party.members().forEach((u, name) -> names.add((party.leads(u) ? "§6" : "§f") + name + (Bukkit.getPlayer(u) == null ? " §8(offline)" : "")));
        Msg.info(p, "Your party (" + names.size() + " of " + settings.getInt("parties.max-members") + "): " + String.join("§7, ", names));
    }

    // ---- coming and going

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        book.back(e.getPlayer().getUniqueId(), e.getPlayer().getName());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID uuid = e.getPlayer().getUniqueId();
        Party party = book.of(uuid);
        if (party == null) return;
        book.gone(uuid, now());
        tell(party, e.getPlayer().getName() + " disconnected and keeps their place for " + settings.getInt("parties.offline-minutes") + " minutes.");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player p)) return List.of();
        Party party = book.of(p.getUniqueId());
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            out.addAll(List.of("invite", "privacy", "info"));
            if (party == null) out.addAll(List.of("create", "join", "deny"));
            else out.addAll(List.of("leave", "chat", "tp", "come"));
            if (party != null && party.leads(p.getUniqueId())) out.addAll(List.of("summon", "kick", "leader", "disband"));
        } else {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "invite" -> { if (args.length == 2) out.addAll(Lookup.visibleTo(p)); }
                case "join", "accept", "deny" -> {
                    if (args.length == 2) for (long id : invites.openFor(p.getUniqueId())) if (book.byId(id) != null) out.add(book.byId(id).members().get(book.byId(id).leader()));
                }
                case "kick", "leader", "tp" -> { if (args.length == 2 && party != null) out.addAll(party.members().values()); }
                case "privacy" -> out.addAll(PrivacyCommand.complete(args, Privacy.Choice.PARTY_INVITES));
                default -> { }
            }
        }
        return Lookup.matching(out, args);
    }
}
