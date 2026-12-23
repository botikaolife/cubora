package com.mcserver.discordbot.game.faction;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.SavedLocation;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.faction.FactionBook.Chunk;
import com.mcserver.discordbot.game.faction.FactionBook.Faction;
import com.mcserver.discordbot.game.faction.FactionBook.Member;
import com.mcserver.discordbot.game.faction.FactionBook.Power;
import com.mcserver.discordbot.game.faction.FactionBook.Relation;
import com.mcserver.discordbot.game.faction.FactionBook.Role;
import com.mcserver.discordbot.game.mod.ModService;
import com.mcserver.discordbot.game.mode.LandGuard;
import com.mcserver.discordbot.game.mode.ModeWorlds;
import com.mcserver.discordbot.game.mode.WorldList;
import com.mcserver.discordbot.game.teleport.TeleportService;
import com.mcserver.discordbot.game.util.Confirm;
import com.mcserver.discordbot.game.util.Invites;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.hook.Outside;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Names;
import com.mcserver.discordbot.game.util.Places;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The {@code factions} module: groups with land, power, allies and enemies. A faction can hold one chunk per point of
 * power; dying costs power and time gives it back. With {@code factions.raids} on, enemies may take land from a
 * faction that holds more than its power. Everything is kept in memory on the main thread and written straight
 * through; if a write fails the stored state is loaded again, so memory and disk cannot drift apart.
 */
public final class FactionsModule extends LandGuard implements CommandExecutor, TabCompleter {

    public static final String ADMIN = "minecord.factions.admin";
    public static final String BYPASS = "minecord.factions.bypass";

    private final Plugin plugin;
    private final Outside outside;
    /** Asks other plugins through the API's claim event. */
    private volatile java.util.function.BiPredicate<Player, org.bukkit.Chunk> mayClaim = (player, chunk) -> true;
    private final Database db;
    private final GameConfig config;
    private final SettingsService settings;
    private final FactionStore store;
    private final TeleportService teleports;
    private final ModService mod;
    private final PlayerDirectory directory;
    private final AuditLog audit;
    private final Invites invites = new Invites();
    private final Confirm confirm = new Confirm();
    private FactionBook book = new FactionBook();
    private boolean loaded;

    public FactionsModule(Plugin plugin, Database db, GameConfig config, SettingsService settings, FactionStore store, TeleportService teleports,
                          ModService mod, PlayerDirectory directory, AuditLog audit, Outside outside) {
        this.outside = outside;
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.settings = settings;
        this.store = store;
        this.teleports = teleports;
        this.mod = mod;
        this.directory = directory;
        this.audit = audit;
    }

    /** Loads before the module counts as running, so faction land is never unprotected. */
    public void start() {
        book = store.load();
        loaded = true;
    }

    public void stop() {
        loaded = false;
        book.clear();
        invites.clear();
        confirm.clear();
        forgetWarnings();
    }

    /** Writes a change that memory already has. */
    private void save(Runnable write) {
        Tasks.db(plugin, db, () -> {
            write.run();
            return true;
        }, ok -> {
            if (ok != null || !loaded) return;
            plugin.getLogger().warning("A faction change could not be saved; loading the stored factions again.");
            Tasks.db(plugin, db, store::load, fresh -> { if (fresh != null && loaded) book = fresh; });
        });
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    // ---- land

    @Override
    protected boolean covers(World world) {
        return !ModeWorlds.reserved(world.getName());
    }

    @Override
    protected Object region(World world, int x, int z) {
        Faction f = book.at(new Chunk(world.getName(), x >> 4, z >> 4));
        return f == null ? null : f.id;
    }

    private static Chunk chunk(Location at) {
        return new Chunk(at.getWorld().getName(), at.getBlockX() >> 4, at.getBlockZ() >> 4);
    }

    @Override
    protected boolean mayBuild(Player player, Location at) {
        Faction owner = book.at(chunk(at));
        return owner == null || owner.member(player.getUniqueId()) != null || player.hasPermission(BYPASS);
    }

    @Override
    protected boolean mayUse(Player player, Location at) {
        return mayBuild(player, at);
    }

    @Override
    protected String refusal(Player player, Location at) {
        Faction owner = book.at(chunk(at));
        return "This land belongs to " + (owner == null ? "a faction" : owner.name) + ".";
    }

    @Override
    protected boolean explosionsBreak(Location at) {
        return !settings.getBoolean("factions.block-explosions") || book.at(chunk(at)) == null;
    }

    @Override
    protected boolean mayFight(Player attacker, Player victim) {
        if (settings.getBoolean("factions.friendly-fire")) return true;
        Faction a = book.of(attacker.getUniqueId());
        Relation r = a == null ? Relation.NEUTRAL : book.relation(a, book.of(victim.getUniqueId()));
        return r != Relation.SAME && r != Relation.ALLY;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent e) {
        long loss = settings.getInt("factions.death-power");
        Player p = e.getEntity();
        if (loss == 0 || !covers(p.getWorld())) return;
        Power left = new Power((int) Math.max(0, power(p.getUniqueId()) - loss), now());
        book.power(p.getUniqueId(), left);
        save(() -> store.power(p.getUniqueId(), left));
        Msg.info(p, "You lost power and now have " + left.amount() + ". It returns with time.");
    }

    private int power(UUID uuid) {
        return book.power(uuid, now(), settings.getInt("factions.max-power"), settings.getInt("factions.power-minutes"));
    }

    private int power(Faction f) {
        return book.power(f, now(), settings.getInt("factions.max-power"), settings.getInt("factions.power-minutes"));
    }

    // ---- commands

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "info" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "list", "top" -> list(sender);
            case "info", "who" -> info(sender, args);
            case "admin" -> admin(sender, args);
            case "help" -> help(sender);
            default -> {
                if (sender instanceof Player player) player(player, sub, args);
                else Msg.err(sender, "From the console: /faction list, info <faction> or admin.");
            }
        }
        return true;
    }

    private static void help(CommandSender to) {
        Msg.info(to, "/faction create <name> | invite <player> | join <faction> | leave | info [faction] | list | claim | unclaim | map | home | sethome | chat <message> | kick, promote, demote, leader <player> | ally, enemy, neutral <faction> | disband");
    }

    private void player(Player p, String sub, String[] args) {
        String arg = args.length > 1 ? args[1] : "";
        if (sub.equals("create")) {
            create(p, arg);
            return;
        }
        if (sub.equals("join") || sub.equals("accept")) {
            join(p, arg);
            return;
        }
        if (sub.equals("map")) {
            map(p);
            return;
        }
        Faction f = book.of(p.getUniqueId());
        if (f == null) {
            if (List.of("invite", "leave", "claim", "unclaim", "home", "sethome", "chat", "kick", "promote", "demote", "leader", "ally", "enemy", "neutral", "disband").contains(sub)) {
                Msg.err(p, "You are not in a faction. Start one with /faction create <name>.");
            } else help(p);
            return;
        }
        Role role = f.member(p.getUniqueId()).role();
        switch (sub) {
            case "leave" -> leave(p, f, role);
            case "home" -> home(p, f);
            case "chat", "c" -> chat(p, f, Lookup.rest(args, 1));
            case "invite", "claim", "unclaim", "sethome", "kick", "ally", "enemy", "neutral" -> {
                if (!role.manages()) Msg.err(p, "Only the leader and officers can do that.");
                else manage(p, f, role, sub, arg);
            }
            case "promote", "demote", "leader", "disband" -> {
                if (role != Role.LEADER) Msg.err(p, "Only the leader can do that.");
                else lead(p, f, sub, arg);
            }
            default -> help(p);
        }
    }

    private void create(Player p, String name) {
        if (book.of(p.getUniqueId()) != null) {
            Msg.err(p, "You are already in a faction.");
            return;
        }
        if (!Names.isValid(name) || name.length() < 3 || name.length() > 16) {
            Msg.err(p, "Usage: /faction create <name> - 3 to 16 letters, numbers, _ or -.");
            return;
        }
        long cents = settings.getInt("factions.create-cost") * 100;
        if (cents > 0 && !settings.isModuleEnabled("economy")) {
            Msg.err(p, "Starting a faction costs money, and the economy is off on this server.");
            return;
        }
        if (cents > 0 && !confirm.check(p.getUniqueId(), "create " + name)) {
            Msg.info(p, "Starting a faction costs " + Money.format(cents, config.currencySymbol()) + ". Type it again within 30 seconds to pay.");
            return;
        }
        UUID uuid = p.getUniqueId();
        Tasks.db(plugin, db, () -> store.create(name, uuid, p.getName(), cents, now()), id -> {
            if (id == null) Msg.err(p, "Could not start the faction (database error). Nothing was taken.");
            else if (id == 0) Msg.err(p, "That name is taken.");
            else if (id < 0) Msg.err(p, "You need " + Money.format(cents, config.currencySymbol()) + ".");
            else if (loaded) {
                if (book.byId(id) == null) book.put(book.add(id, name, ""), new Member(uuid, p.getName(), Role.LEADER));
                Msg.ok(p, "You lead " + name + ". Claim the chunk you stand in with /faction claim and invite players with /faction invite.");
            }
        });
    }

    private void join(Player p, String name) {
        Faction f = book.byName(name);
        if (book.of(p.getUniqueId()) != null) Msg.err(p, "You are already in a faction.");
        else if (f == null) Msg.err(p, "Usage: /faction join <faction> - after they invited you.");
        else if (f.members().size() >= settings.getInt("factions.max-members")) Msg.err(p, f.name + " is full.");
        else if (!invites.take(p.getUniqueId(), f.id)) Msg.err(p, "You have no open invitation from " + f.name + ".");
        else {
            Member m = new Member(p.getUniqueId(), p.getName(), Role.MEMBER);
            book.put(f, m);
            save(() -> store.member(f.id, m));
            tell(f, p.getName() + " joined the faction.");
        }
    }

    private void leave(Player p, Faction f, Role role) {
        if (role == Role.LEADER) {
            Msg.err(p, "Hand the faction over first (/faction leader <player>), or end it with /faction disband.");
            return;
        }
        tell(f, p.getName() + " left the faction.");
        remove(f, p.getUniqueId());
    }

    private void remove(Faction f, UUID uuid) {
        book.remove(f, uuid);
        save(() -> store.leave(uuid));
    }

    private void home(Player p, Faction f) {
        SavedLocation saved = Places.read(f.home);
        Location at = saved == null ? null : saved.toLocation();
        if (at == null) Msg.err(p, "Your faction has no home. An officer sets it with /faction sethome.");
        else if (book.at(chunk(at)) != f) Msg.err(p, "Your faction no longer owns the land its home is on.");
        else teleports.teleport(p, at, "home", f.name + "'s home", true, null);
    }

    private void chat(Player p, Faction f, String text) {
        if (text.isEmpty()) Msg.info(p, "Usage: /faction chat <message>");
        else if (mod.activeMute(p.getUniqueId()).isPresent()) Msg.err(p, "You are muted.");
        else for (Member m : f.members()) {
            Player to = Bukkit.getPlayer(m.uuid());
            if (to != null) Msg.raw(to, "§2[" + f.name + "] §a" + p.getName() + "§7: §f" + text.replace('§', ' '));
        }
    }

    private void manage(Player p, Faction f, Role role, String sub, String arg) {
        switch (sub) {
            case "invite" -> {
                Player to = Bukkit.getPlayerExact(arg);
                if (to == null || !p.canSee(to)) Msg.err(p, "Usage: /faction invite <online player>");
                else if (book.of(to.getUniqueId()) != null) Msg.err(p, to.getName() + " is already in a faction.");
                else if (f.members().size() >= settings.getInt("factions.max-members")) Msg.err(p, "Your faction is full.");
                else if (!invites.add(to.getUniqueId(), f.id)) Msg.err(p, to.getName() + " already has an open invitation.");
                else {
                    Msg.ok(p, "Invited " + to.getName() + ".");
                    Msg.info(to, p.getName() + " invites you to the faction " + f.name + ". Type /faction join " + f.name + " within 2 minutes.");
                }
            }
            case "claim" -> claim(p, f);
            case "unclaim" -> {
                Chunk c = chunk(p.getLocation());
                if (book.at(c) != f) Msg.err(p, "This chunk is not yours.");
                else {
                    free(c);
                    Msg.ok(p, "This chunk is free again.");
                }
            }
            case "sethome" -> {
                if (book.at(chunk(p.getLocation())) != f) Msg.err(p, "The home must be on your own land.");
                else {
                    f.home = Places.write(SavedLocation.of(p.getLocation()));
                    String home = f.home;
                    save(() -> store.home(f.id, home));
                    Msg.ok(p, "Faction home set.");
                }
            }
            case "kick" -> {
                Member m = f.member(arg);
                if (m == null || m.uuid().equals(p.getUniqueId())) Msg.err(p, "Usage: /faction kick <member>");
                else if (m.role().compareTo(role) >= 0) Msg.err(p, "You can only kick members below your role.");
                else {
                    remove(f, m.uuid());
                    tell(f, m.name() + " was kicked by " + p.getName() + ".");
                    Player gone = Bukkit.getPlayer(m.uuid());
                    if (gone != null) Msg.info(gone, "You were kicked from " + f.name + ".");
                }
            }
            default -> relate(p, f, sub, arg);
        }
    }

    public void mayClaim(java.util.function.BiPredicate<Player, org.bukkit.Chunk> asked) {
        this.mayClaim = asked;
    }

    private void claim(Player p, Faction f) {
        String world = p.getWorld().getName();
        if (ModeWorlds.reserved(world) || WorldList.contains(settings.get("factions.blocked-worlds"), world)) {
            Msg.err(p, "Factions cannot claim land in this world.");
            return;
        }
        if (!outside.allows(p, p.getLocation(), com.mcserver.discordbot.api.LandGuard.Use.CLAIM) || !mayClaim.test(p, p.getLocation().getChunk())) {
            Msg.err(p, "This land is protected and cannot be claimed.");
            return;
        }
        Chunk c = chunk(p.getLocation());
        Faction owner = book.at(c);
        FactionBook.Claim r = book.claim(f, c, settings.getBoolean("factions.raids"), now(), settings.getInt("factions.max-power"), settings.getInt("factions.power-minutes"));
        switch (r) {
            case ALREADY_YOURS -> Msg.info(p, "Your faction already owns this chunk.");
            case NO_POWER -> Msg.err(p, "Your faction holds " + book.landOf(f) + " chunks and has " + power(f) + " power. More members or time give more power.");
            case TAKEN -> Msg.err(p, "This land belongs to " + owner.name + ".");
            default -> {
                book.own(c, f.id);
                save(() -> store.own(c, f.id));
                Msg.ok(p, "Claimed. Your faction holds " + book.landOf(f) + " of " + power(f) + " chunks.");
                if (r == FactionBook.Claim.OVERCLAIM) {
                    tell(owner, "§c" + f.name + " took a chunk of your land at " + (c.x() << 4) + ", " + (c.z() << 4) + "!");
                    tell(f, p.getName() + " took land from " + owner.name + ".");
                }
            }
        }
    }

    private void free(Chunk c) {
        book.free(c);
        save(() -> store.free(c));
    }

    private void relate(Player p, Faction f, String sub, String arg) {
        Faction other = book.byName(arg);
        if (other == null || other == f) {
            Msg.err(p, "Usage: /faction " + sub + " <other faction>");
            return;
        }
        Relation before = book.relation(f, other);
        Boolean ally = sub.equals("neutral") ? null : Boolean.valueOf(sub.equals("ally"));
        set(f, other, ally);
        // Ending an alliance or declaring war also takes back the other side's agreement, so peace is asked for again.
        if (!Boolean.TRUE.equals(ally) && book.wantsAlly(other, f)) set(other, f, null);
        Relation after = book.relation(f, other);
        if (after != before) {
            String text = switch (after) {
                case ALLY -> " are now allies.";
                case ENEMY -> " are now enemies.";
                default -> " are now neutral.";
            };
            tell(f, f.name + " and " + other.name + text);
            tell(other, f.name + " and " + other.name + text);
        } else if (Boolean.TRUE.equals(ally) && after != Relation.ALLY) {
            Msg.ok(p, after == Relation.ENEMY ? "Offered. " + other.name + " still counts you as an enemy." : "Offered. " + other.name + " accepts with /faction ally " + f.name + ".");
            tell(other, f.name + " offers an alliance. An officer accepts with /faction ally " + f.name + ".");
        } else if (ally == null && after == Relation.ENEMY) {
            Msg.info(p, other.name + " still counts you as an enemy.");
        } else Msg.info(p, "Nothing changed.");
    }

    private void set(Faction from, Faction to, Boolean ally) {
        book.link(from.id, to.id, ally);
        save(() -> store.link(from.id, to.id, ally));
    }

    private void lead(Player p, Faction f, String sub, String arg) {
        if (sub.equals("disband")) {
            if (!confirm.check(p.getUniqueId(), "disband " + f.id)) {
                Msg.info(p, "This ends " + f.name + " and frees its " + book.landOf(f) + " chunks. It cannot be undone. Type it again within 30 seconds to confirm.");
                return;
            }
            disband(f);
            return;
        }
        Member m = f.member(arg);
        if (m == null || m.uuid().equals(p.getUniqueId())) {
            Msg.err(p, "Usage: /faction " + sub + " <member>");
            return;
        }
        if (sub.equals("leader")) {
            if (!confirm.check(p.getUniqueId(), "leader " + m.uuid())) {
                Msg.info(p, m.name() + " will lead " + f.name + " and you become an officer. Type it again within 30 seconds to confirm.");
                return;
            }
            Member old = new Member(p.getUniqueId(), p.getName(), Role.OFFICER);
            Member next = new Member(m.uuid(), m.name(), Role.LEADER);
            book.put(f, old);
            book.put(f, next);
            save(() -> store.transfer(f.id, old, next));
            tell(f, m.name() + " now leads " + f.name + ".");
            return;
        }
        Role role = sub.equals("promote") ? Role.OFFICER : Role.MEMBER;
        if (m.role() == role) {
            Msg.info(p, m.name() + " already is " + (role == Role.OFFICER ? "an officer." : "a member."));
            return;
        }
        Member changed = new Member(m.uuid(), m.name(), role);
        book.put(f, changed);
        save(() -> store.member(f.id, changed));
        tell(f, m.name() + " is now " + (role == Role.OFFICER ? "an officer." : "a member."));
    }

    private void disband(Faction f) {
        tell(f, f.name + " was disbanded.");
        book.disband(f);
        save(() -> store.disband(f.id));
    }

    private static void tell(Faction f, String text) {
        for (Member m : f.members()) {
            Player to = Bukkit.getPlayer(m.uuid());
            if (to != null) Msg.info(to, text);
        }
    }

    // ---- looking

    private void list(CommandSender to) {
        List<Faction> all = book.ranked();
        if (all.isEmpty()) {
            Msg.info(to, "There are no factions yet.");
            return;
        }
        int n = 0;
        for (Faction f : all) {
            if (++n > 15) break;
            Msg.raw(to, "§7" + n + ". §a" + f.name + " §7- " + book.landOf(f) + " land, " + power(f) + " power, " + f.members().size() + " members");
        }
        if (all.size() > 15) Msg.raw(to, "§7and " + (all.size() - 15) + " more");
    }

    private void info(CommandSender to, String[] args) {
        Faction f;
        if (args.length > 1) f = book.byName(args[1]);
        else f = to instanceof Player p ? book.of(p.getUniqueId()) : null;
        if (f == null) {
            if (args.length > 1) Msg.err(to, "No faction is called " + args[1] + ".");
            else help(to);
            return;
        }
        Msg.raw(to, "§a" + f.name + " §7- land " + book.landOf(f) + ", power " + power(f) + " of " + f.members().size() * settings.getInt("factions.max-power"));
        List<String> members = new ArrayList<>();
        for (Member m : f.members()) members.add((m.role() == Role.LEADER ? "§6" : m.role() == Role.OFFICER ? "§e" : "§f") + m.name() + "§7 (" + power(m.uuid()) + ")");
        Msg.raw(to, "§7Members: " + String.join("§7, ", members));
        List<String> allies = book.names(f, Relation.ALLY);
        List<String> enemies = book.names(f, Relation.ENEMY);
        if (!allies.isEmpty()) Msg.raw(to, "§7Allies: §b" + String.join(", ", allies));
        if (!enemies.isEmpty()) Msg.raw(to, "§7Enemies: §c" + String.join(", ", enemies));
    }

    /** The chunks around the player, north up. */
    private void map(Player p) {
        Chunk here = chunk(p.getLocation());
        Faction mine = book.of(p.getUniqueId());
        for (int dz = -4; dz <= 4; dz++) {
            StringBuilder row = new StringBuilder();
            for (int dx = -9; dx <= 9; dx++) {
                Faction f = book.at(new Chunk(here.world(), here.x() + dx, here.z() + dz));
                String colour = f == null ? "§8" : switch (mine == null ? Relation.NEUTRAL : book.relation(mine, f)) {
                    case SAME -> "§a";
                    case ALLY -> "§b";
                    case ENEMY -> "§c";
                    default -> "§f";
                };
                row.append(colour).append(dx == 0 && dz == 0 ? '+' : f == null ? '-' : '#');
            }
            Msg.raw(p, row.toString());
        }
        Faction at = book.at(here);
        Msg.raw(p, "§7You are at +, north is up. §aYours §bally §cenemy §fother§7. Here: " + (at == null ? "free land" : at.name));
    }

    // ---- staff

    private void admin(CommandSender sender, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            Msg.err(sender, "You don't have permission.");
            return;
        }
        String sub = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        String arg = args.length > 2 ? args[2] : "";
        switch (sub) {
            case "disband" -> {
                Faction f = book.byName(arg);
                if (f == null) Msg.err(sender, "Usage: /faction admin disband <faction>");
                else if (!confirm.check(sender.getName(), "disband " + f.id)) Msg.info(sender, "This ends " + f.name + " for its " + f.members().size() + " members. Type it again within 30 seconds to confirm.");
                else {
                    disband(f);
                    audit.record(sender.getName(), "faction-disband", f.name, "");
                    Msg.ok(sender, f.name + " is gone.");
                }
            }
            case "unclaim" -> {
                Chunk c = sender instanceof Player p ? chunk(p.getLocation()) : null;
                Faction f = c == null ? null : book.at(c);
                if (f == null) Msg.err(sender, "Stand on faction land first.");
                else {
                    free(c);
                    audit.record(sender.getName(), "faction-unclaim", f.name, c.world() + " " + c.x() + "," + c.z());
                    Msg.ok(sender, "Took this chunk from " + f.name + ".");
                }
            }
            case "power" -> {
                long max = settings.getInt("factions.max-power");
                int amount;
                try {
                    amount = args.length == 4 ? Integer.parseInt(args[3]) : -1;
                } catch (NumberFormatException e) {
                    amount = -1;
                }
                if (amount < 0 || amount > max) {
                    Msg.err(sender, "Usage: /faction admin power <player> <0-" + max + ">");
                    return;
                }
                Power set = new Power(amount, now());
                Lookup.player(plugin, db, directory, sender, arg, who -> {
                    book.power(who.uuid(), set);
                    save(() -> store.power(who.uuid(), set));
                    audit.record(sender.getName(), "faction-power", who.name(), String.valueOf(set.amount()));
                    Msg.ok(sender, who.name() + " now has " + set.amount() + " power.");
                });
            }
            default -> Msg.info(sender, "/faction admin disband <faction> | unclaim | power <player> <amount>");
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        boolean admin = sender.hasPermission(ADMIN);
        String sub = args[0].toLowerCase(Locale.ROOT);
        Faction mine = sender instanceof Player p ? book.of(p.getUniqueId()) : null;
        if (args.length == 1) {
            out.addAll(List.of("info", "list", "map", "help"));
            out.addAll(mine == null ? List.of("create", "join") : List.of("invite", "leave", "claim", "unclaim", "home", "sethome", "chat", "kick", "promote", "demote", "leader", "ally", "enemy", "neutral", "disband"));
            if (admin) out.add("admin");
        } else if (args.length == 2) {
            switch (sub) {
                case "info", "who", "join", "accept", "ally", "enemy", "neutral" -> { for (Faction f : book.ranked()) out.add(f.name); }
                case "invite" -> out.addAll(Lookup.onlineNames());
                case "kick", "promote", "demote", "leader" -> { if (mine != null) for (Member m : mine.members()) out.add(m.name()); }
                case "admin" -> { if (admin) out.addAll(List.of("disband", "unclaim", "power")); }
                default -> { }
            }
        } else if (args.length == 3 && admin && sub.equals("admin")) {
            if (args[1].equalsIgnoreCase("disband")) for (Faction f : book.ranked()) out.add(f.name);
            else if (args[1].equalsIgnoreCase("power")) out.addAll(Lookup.onlineNames());
        }
        return Lookup.matching(out, args);
    }
}
