package com.mcserver.discordbot.game.perm;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.hook.Outside;
import com.mcserver.discordbot.game.social.SocialRules;
import com.mcserver.discordbot.game.util.Confirm;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Names;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * The {@code groups} module: permission groups and memberships that end by themselves, with {@code /group}. While
 * LuckPerms is on the server it does that job, and this module keeps its data but grants nothing. Main thread only,
 * except {@link #prefix}, {@link #suffix}, {@link #shownGroup} and {@link #ends}.
 */
public final class GroupsModule implements CommandExecutor, TabCompleter, Listener {

    public static final String OWN = "cubora.groups";
    public static final String GIVE = "cubora.groups.give";
    public static final String ADMIN = "cubora.groups.admin";
    /** Each player's permissions hang under one permission with this name and their id, so they change in one go. */
    private static final String HOLDER = "cuboragroup.";
    private static final int MAX_TEXT = 48;
    /** The group of the player named in {@code groups.owner}. It is only for show: it starts without permissions. */
    static final String OWNER_GROUP = "owner";
    private static final String OWNER_PREFIX = "&c[Owner] ";
    private static final Set<String> STAFF = Set.of("list", "info", "members", "player", "history", "check", "give", "take", "menu");
    private static final Set<String> OWNER = Set.of("create", "delete", "set", "parent", "perm");

    /** What a player has from here right now. */
    private record Grant(Player player, Permission permission, PermissionAttachment attachment) { }

    /** For other threads: chat and placeholders. */
    private record Look(String prefix, String suffix, String group, long ends) { }

    private final Plugin plugin;
    private final Database db;
    private final SettingsService settings;
    private final GroupStore store;
    private final PlayerDirectory directory;
    private final AuditLog audit;
    private final Predicate<String> isRank;
    private final Confirm confirm = new Confirm();
    private final Map<UUID, Grant> grants = new HashMap<>();
    private final Map<UUID, Look> looks = new ConcurrentHashMap<>();
    /** Owners whose line in the player list carries the label, with the label. */
    private final Map<UUID, String> badges = new HashMap<>();
    private GroupBook book = new GroupBook();
    private BukkitTask sweeper;
    private boolean aside;

    /** @param isRank whether ranks.yml has a rank with this name: being in a group gives the rank with its name */
    public GroupsModule(Plugin plugin, Database db, SettingsService settings, GroupStore store, PlayerDirectory directory, AuditLog audit, Outside outside, Predicate<String> isRank) {
        this.isRank = isRank;
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        this.store = store;
        this.directory = directory;
        this.audit = audit;
        outside.ownTexts(this::prefix, this::suffix);
    }

    public void start() {
        book = store.load();
        aside = luckPerms();
        if (aside) plugin.getLogger().info("LuckPerms is installed, so Cubora's own permission groups grant nothing. Use LuckPerms for groups.");
        sweep();
        applyAll();
        sweeper = Bukkit.getScheduler().runTaskTimer(plugin, this::sweep, 100, 100);
    }

    public void stop() {
        if (sweeper != null) sweeper.cancel();
        sweeper = null;
        for (UUID u : List.copyOf(badges.keySet())) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) unbadge(p);
        }
        badges.clear();
        for (UUID u : List.copyOf(grants.keySet())) {
            Player p = drop(u);
            if (p != null && p.isOnline()) p.updateCommands();
        }
        looks.clear();
        confirm.clear();
    }

    private static boolean luckPerms() {
        return Bukkit.getPluginManager().isPluginEnabled("LuckPerms");
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    // ---- giving permissions

    private void sweep() {
        if (aside != luckPerms()) {
            aside = !aside;
            applyAll();
        }
        long now = now();
        for (GroupBook.Member m : book.ended(now)) {
            book.take(m.uuid(), m.group());
            db.async(() -> store.take(m, "END", "time", "", now));
            Player p = Bukkit.getPlayer(m.uuid());
            if (p == null) continue;
            apply(p);
            Msg.info(p, "Your time in the group " + m.group() + " is over.");
        }
        // Again each time: the setting may have just changed, and other features write the player list too.
        for (Player p : Bukkit.getOnlinePlayers()) {
            crown(p);
            badge(p);
        }
    }

    // ---- the owner

    private boolean isOwner(String name) {
        return isOwner(settings.get("groups.owner"), name);
    }

    static boolean isOwner(String setting, String name) {
        return setting != null && !setting.isBlank() && setting.strip().equalsIgnoreCase(name);
    }

    /** Puts the player named in {@code groups.owner} into the owner group, which is made the first time. */
    private void crown(Player p) {
        if (aside || !isOwner(p.getName()) || book.member(p.getUniqueId(), OWNER_GROUP) != null) return;
        GroupBook.Group g = book.group(OWNER_GROUP);
        if (g == null) {
            g = new GroupBook.Group(OWNER_GROUP, GroupBook.MAX_WEIGHT);
            g.prefix = OWNER_PREFIX;
            book.add(g);
            save(g);
        }
        long now = now();
        GroupBook.Member m = new GroupBook.Member(p.getUniqueId(), p.getName(), OWNER_GROUP, "Cubora", "runs the server", now, 0);
        book.put(m);
        db.async(() -> store.put(m, "GIVE", "Cubora", now));
        audit.record("Cubora", "group.give", p.getName(), OWNER_GROUP + " forever: groups.owner");
        apply(p);
        Msg.ok(p, "You run this server, so you have the Owner rank now.");
    }

    /** The owner's prefix as it is shown, or null for everyone else. Any thread. */
    private Component label(UUID u) {
        Look look = look(u);
        return OWNER_GROUP.equals(look.group) && !look.prefix.isBlank()
                ? LegacyComponentSerializer.legacySection().deserialize(SocialRules.colour(look.prefix)) : null;
    }

    private static String plain(Component text) {
        return PlainTextComponentSerializer.plainText().serialize(text);
    }

    /** In the player list, in front of whatever name is there. */
    private void badge(Player p) {
        Component label = label(p.getUniqueId());
        String mark = label == null ? "" : plain(label).strip();
        String before = badges.get(p.getUniqueId());
        if (before != null && !before.equals(mark)) unbadge(p);
        if (mark.isEmpty() || plain(p.playerListName()).contains(mark)) return;
        p.playerListName(label.append(Component.empty().append(p.playerListName())));
        badges.put(p.getUniqueId(), mark);
    }

    private void unbadge(Player p) {
        String mark = badges.remove(p.getUniqueId());
        if (mark != null && plain(p.playerListName()).startsWith(mark))
            p.playerListName(LegacyComponentSerializer.legacySection().deserialize(p.getDisplayName()));
    }

    /** In chat too, also where Minecraft's own chat format is used. Not twice where the format names the prefix. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        Component label = label(e.getPlayer().getUniqueId());
        if (label == null) return;
        String mark = plain(label).strip();
        ChatRenderer before = e.renderer();
        e.renderer((source, displayName, message, viewer) -> {
            Component line = before.render(source, displayName, message, viewer);
            return plain(line).contains(mark) ? line : label.append(line);
        });
    }

    private void applyAll() {
        for (Player p : Bukkit.getOnlinePlayers()) apply(p);
    }

    /** Makes the player's permissions match their groups in the world they are in. */
    private void apply(Player p) {
        UUID u = p.getUniqueId();
        long now = now();
        if (aside) {
            looks.remove(u);
            if (drop(u) != null) p.updateCommands();
            return;
        }
        List<GroupBook.Group> direct = book.direct(u, now);
        String top = direct.isEmpty() ? "" : direct.get(direct.size() - 1).name;
        GroupBook.Member m = top.isEmpty() ? null : book.member(u, top);
        looks.put(u, new Look(book.text(u, now, g -> g.prefix), book.text(u, now, g -> g.suffix), top, m == null ? 0 : m.expires()));

        // Whoever registered a name with rights gets them once the owner has said that it is them.
        Map<String, Boolean> want = com.mcserver.discordbot.game.login.LoginModule.unproven(u) ? Map.of() : resolve(u, p.getWorld().getName());
        Grant g = grants.get(u);
        if (g != null && g.player != p) {
            drop(u);
            g = null;
        }
        if (g == null ? want.isEmpty() : List.copyOf(g.permission.getChildren().entrySet()).equals(List.copyOf(want.entrySet()))) return;
        if (g == null) {
            Permission holder = new Permission(HOLDER + u, PermissionDefault.FALSE);
            Bukkit.getPluginManager().removePermission(holder.getName());
            Bukkit.getPluginManager().addPermission(holder);
            holder.getChildren().putAll(want);
            g = new Grant(p, holder, p.addAttachment(plugin, holder.getName(), true));
            grants.put(u, g);
        } else {
            g.permission.getChildren().clear();
            g.permission.getChildren().putAll(want);
            p.recalculatePermissions();
        }
        if (p.isOnline()) p.updateCommands();
    }

    private Map<String, Boolean> resolve(UUID u, String world) {
        Set<String> registered = new TreeSet<>();
        for (Permission perm : Bukkit.getPluginManager().getPermissions()) if (!perm.getName().startsWith(HOLDER)) registered.add(GroupBook.key(perm.getName()));
        return book.resolve(u, world, now(), registered, node -> {
            Permission perm = Bukkit.getPluginManager().getPermission(node);
            return perm == null ? null : perm.getChildren();
        });
    }

    /** Takes everything of ours away. Returns whose it was, or null. */
    private Player drop(UUID u) {
        Grant g = grants.remove(u);
        if (g == null) return null;
        Bukkit.getPluginManager().removePermission(g.permission);
        g.attachment.remove();
        return g.player;
    }

    /** Before anything else asks: maintenance mode and other join checks look at permissions too. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onLogin(PlayerLoginEvent e) {
        apply(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRefused(PlayerLoginEvent e) {
        if (e.getResult() == PlayerLoginEvent.Result.ALLOWED) return;
        drop(e.getPlayer().getUniqueId());
        looks.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        apply(p); // the world is known for sure now
        if (aside) return;
        crown(p);
        Tasks.sync(plugin, () -> {
            if (sweeper != null && p.isOnline()) badge(p);
        });
        long now = now();
        long notice = settings.getInt("groups.notice-days") * 86_400;
        for (GroupBook.Member m : book.of(p.getUniqueId())) {
            if (!m.name().equals(p.getName())) book.put(new GroupBook.Member(m.uuid(), p.getName(), m.group(), m.by(), m.reason(), m.since(), m.expires()));
            if (m.timed() && m.expires() - now <= notice) Msg.info(p, "Your group " + m.group() + " ends in " + Durations.format(m.expires() - now) + ".");
        }
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        apply(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        // Later, so that whoever else handles this still sees their permissions.
        UUID u = e.getPlayer().getUniqueId();
        badges.remove(u);
        Tasks.sync(plugin, () -> {
            if (Bukkit.getPlayer(u) != null) return;
            drop(u);
            looks.remove(u);
        });
    }

    /** Another plugin brings permissions that a rule with a star may cover. */
    @EventHandler
    public void onPlugin(PluginEnableEvent e) {
        Tasks.sync(plugin, () -> {
            if (sweeper != null) applyAll();
        });
    }

    // ---- what others show. Any thread

    private Look look(UUID u) {
        return looks.getOrDefault(u, new Look("", "", "", 0));
    }

    String prefix(UUID u) {
        return look(u).prefix;
    }

    String suffix(UUID u) {
        return look(u).suffix;
    }

    /** The name of the player's most important group, or "". */
    public String shownGroup(UUID u) {
        return look(u).group;
    }

    /** When that group ends in epoch seconds, 0 = never. */
    public long ends(UUID u) {
        return look(u).ends;
    }

    // ---- /group

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (sub.isEmpty()) {
            if (sender instanceof Player p) own(p);
            else list(sender);
            return true;
        }
        if (OWNER.contains(sub) ? !sender.hasPermission(ADMIN) : STAFF.contains(sub) && !staff(sender)) {
            Msg.err(sender, "You don't have permission to do that.");
            return true;
        }
        if (aside && (sub.equals("give") || OWNER.contains(sub))) Msg.info(sender, "LuckPerms is installed, so what you set here is saved but grants nothing. Use /lp for groups.");
        switch (sub) {
            case "list" -> list(sender);
            case "menu" -> {
                if (sender instanceof Player p) MenuManager.open(p, groupsPage(p));
                else list(sender);
            }
            case "info" -> withGroup(sender, args, 1, g -> info(sender, g));
            case "members" -> withGroup(sender, args, 1, g -> members(sender, g));
            case "player" -> withPlayer(sender, args, 1, who -> player(sender, who));
            case "history" -> withPlayer(sender, args, 1, who -> history(sender, who));
            case "check" -> check(sender, args);
            case "give" -> withPlayer(sender, args, 1, who -> withGroup(sender, args, 2, g -> give(sender, who, g, args)));
            case "take" -> withPlayer(sender, args, 1, who -> withGroup(sender, args, 2, g -> take(sender, who, g, Lookup.rest(args, 3))));
            case "create" -> create(sender, args);
            case "delete" -> withGroup(sender, args, 1, g -> delete(sender, g));
            case "set" -> withGroup(sender, args, 1, g -> set(sender, g, args));
            case "parent" -> withGroup(sender, args, 1, g -> parent(sender, g, args));
            case "perm" -> withGroup(sender, args, 1, g -> perm(sender, g, args));
            default -> help(sender);
        }
        return true;
    }

    private static boolean staff(CommandSender s) {
        return s.hasPermission(GIVE) || s.hasPermission(ADMIN);
    }

    private void help(CommandSender to) {
        Msg.info(to, "/group shows your groups.");
        if (staff(to)) {
            Msg.info(to, "Staff: /group menu | list | info <group> | members <group> | player <player> | history <player> | check <player> <permission>");
            Msg.info(to, "/group give <player> <group> [time, like 30d] [reason] and /group take <player> <group> [reason]. Giving it again adds time.");
        }
        if (to.hasPermission(ADMIN)) {
            Msg.info(to, "Set up: /group create <name> [weight] | delete <group> | set <group> weight|prefix|suffix|everyone <value> | parent <group> add|remove <other group>");
            Msg.info(to, "/group perm <group> allow|deny|clear <permission> [world]. The heaviest group wins when two disagree.");
        }
    }

    private interface Then<T> {
        void go(T what);
    }

    private void withGroup(CommandSender sender, String[] args, int at, Then<GroupBook.Group> then) {
        GroupBook.Group g = args.length > at ? book.group(args[at]) : null;
        if (g != null) then.go(g);
        else if (args.length > at) Msg.err(sender, "There is no group called " + args[at] + ". See /group list.");
        else help(sender);
    }

    private void withPlayer(CommandSender sender, String[] args, int at, Then<PlayerDirectory.Known> then) {
        if (args.length > at) Lookup.player(plugin, db, directory, sender, args[at], then::go);
        else help(sender);
    }

    /**
     * Staff may only hand out, take or change what they have themselves; otherwise anyone who may give groups could make
     * themselves owner. Operators and the console may do everything. Tells the sender why not.
     */
    private boolean mayTouch(CommandSender sender, Collection<GroupBook.Rule> rules) {
        if (!(sender instanceof Player p) || p.isOp()) return true;
        for (GroupBook.Rule r : rules) {
            if (GroupBook.wild(r.node()) ? p.isPermissionSet(r.node()) && p.hasPermission(r.node()) : p.hasPermission(r.node())) continue;
            Msg.err(sender, "That needs a permission you don't have yourself: " + r.node() + ".");
            return false;
        }
        return true;
    }

    private boolean mayTouch(CommandSender sender, GroupBook.Group g) {
        if (g.name.equals(OWNER_GROUP) && !sender.hasPermission(ADMIN)) {
            Msg.err(sender, "You don't have permission to do that.");
            return false;
        }
        List<GroupBook.Rule> all = new ArrayList<>();
        for (GroupBook.Group c : book.chain(g)) {
            all.addAll(c.rules());
            if (isRank.test(c.name)) all.add(new GroupBook.Rule("cubora.rank." + c.name, "", true));
        }
        return mayTouch(sender, all);
    }

    private void own(Player p) {
        if (aside) {
            Msg.info(p, "LuckPerms looks after groups on this server.");
            return;
        }
        List<GroupBook.Group> mine = new ArrayList<>(book.direct(p.getUniqueId(), now()));
        if (mine.isEmpty()) Msg.info(p, "You are not in a group.");
        java.util.Collections.reverse(mine);
        for (GroupBook.Group g : mine) Msg.info(p, "§f" + g.name + "§7" + left(book.member(p.getUniqueId(), g.name)));
        if (staff(p)) Msg.info(p, "Staff: /group help");
    }

    private static String left(GroupBook.Member m) {
        return m == null ? "" : m.timed() ? ", " + Durations.format(m.expires() - now()) + " left" : ", forever";
    }

    private void list(CommandSender to) {
        if (book.groups().isEmpty()) Msg.info(to, "There are no groups yet. Make one with /group create <name> [weight].");
        for (GroupBook.Group g : book.groups()) {
            Msg.info(to, "§f" + g.name + " §7weight " + g.weight + ", " + (g.everyone ? "everyone" : book.in(g.name).size() + " members") + ", " + g.rules().size() + " permissions"
                    + (g.parents.isEmpty() ? "" : ", builds on " + String.join(", ", g.parents)));
        }
    }

    private void info(CommandSender to, GroupBook.Group g) {
        Msg.info(to, "§f" + g.name + " §7weight " + g.weight + ", " + (g.everyone ? "everyone is in it" : book.in(g.name).size() + " members")
                + (g.parents.isEmpty() ? "" : ", builds on " + String.join(", ", g.parents)));
        if (!g.prefix.isEmpty() || !g.suffix.isEmpty()) Msg.info(to, "Prefix \"" + g.prefix + "\", suffix \"" + g.suffix + "\"");
        for (GroupBook.Rule r : g.rules()) Msg.info(to, (r.allow() ? "§a+ " : "§c- ") + "§7" + r.node() + (r.world().isEmpty() ? "" : " (in " + r.world() + ")"));
    }

    private void members(CommandSender to, GroupBook.Group g) {
        List<GroupBook.Member> in = book.in(g.name);
        if (in.isEmpty()) Msg.info(to, g.everyone ? "Everyone is in it." : "Nobody is in it.");
        for (GroupBook.Member m : in.subList(0, Math.min(50, in.size()))) Msg.info(to, "§f" + m.name() + "§7" + left(m) + ", given by " + m.by());
        if (in.size() > 50) Msg.info(to, "And " + (in.size() - 50) + " more. /group menu shows them all.");
    }

    private void player(CommandSender to, PlayerDirectory.Known who) {
        List<GroupBook.Group> direct = new ArrayList<>(book.direct(who.uuid(), now()));
        java.util.Collections.reverse(direct);
        if (direct.isEmpty()) Msg.info(to, who.name() + " is in no group.");
        for (GroupBook.Group g : direct) {
            GroupBook.Member m = book.member(who.uuid(), g.name);
            Msg.info(to, "§f" + g.name + "§7" + (m == null ? ", everyone is in it" : left(m) + ", given by " + m.by() + (m.reason().isEmpty() ? "" : ": " + m.reason())));
        }
    }

    private void history(CommandSender to, PlayerDirectory.Known who) {
        Tasks.db(plugin, db, () -> store.history(who.uuid(), 15), rows -> {
            if (rows == null || rows.isEmpty()) {
                Msg.info(to, who.name() + " was never in a group.");
                return;
            }
            for (GroupStore.Change c : rows) {
                String what = switch (c.action()) {
                    case "GIVE" -> "got " + c.group();
                    case "EXTEND" -> "got more time in " + c.group();
                    case "TAKE" -> "lost " + c.group();
                    default -> "time ran out in " + c.group();
                };
                Msg.info(to, Durations.format(now() - c.at()) + " ago: " + what + (c.action().equals("END") ? "" : ", by " + c.actor()) + (c.detail().isEmpty() ? "" : " (" + c.detail() + ")"));
            }
        });
    }

    private void check(CommandSender to, String[] args) {
        Player p = args.length > 2 ? Bukkit.getPlayerExact(args[1]) : null;
        if (p == null) {
            Msg.err(to, "Usage: /group check <online player> <permission>");
            return;
        }
        String node = GroupBook.key(args[2]);
        Boolean ours = aside ? null : resolve(p.getUniqueId(), p.getWorld().getName()).get(node);
        Msg.info(to, p.getName() + (p.hasPermission(node) ? " §ahas§7 " : " §cdoes not have§7 ") + node + " in " + p.getWorld().getName() + ". "
                + (ours == null ? "No group says anything about it" + (p.isOp() ? ", and they are an operator." : ".") : "Their groups " + (ours ? "allow" : "deny") + " it."));
    }

    // ---- members

    private void give(CommandSender by, PlayerDirectory.Known who, GroupBook.Group g, String[] args) {
        long seconds = 0;
        int reasonAt = 3;
        if (args.length > 3) {
            OptionalLong time = args[3].matches("\\d+") ? OptionalLong.empty() : Durations.parseSeconds(args[3]);
            boolean forever = args[3].equalsIgnoreCase("forever") || args[3].equalsIgnoreCase("permanent");
            if (args[3].matches("\\d+\\w?") && (time.isEmpty() || time.getAsLong() < 1 || time.getAsLong() > 100L * 365 * 86_400)) {
                Msg.err(by, "Write the time like 30m, 12h, 30d or 4w, or leave it out for forever.");
                return;
            }
            if (time.isPresent()) seconds = time.getAsLong();
            if (time.isPresent() || forever) reasonAt = 4;
        }
        if (g.everyone) {
            Msg.err(by, "Everyone is in " + g.name + " already.");
            return;
        }
        if (!mayTouch(by, g)) return;
        long now = now();
        GroupBook.Member before = book.member(who.uuid(), g.name);
        if (before != null && !before.timed()) {
            Msg.err(by, who.name() + " is in " + g.name + " forever already.");
            return;
        }
        String reason = Lookup.rest(args, reasonAt);
        if (reason.length() > 100) reason = reason.substring(0, 100);
        GroupBook.Member m = new GroupBook.Member(who.uuid(), who.name(), g.name, by.getName(), reason, before == null ? now : before.since(), GroupBook.expiry(before, now, seconds));
        book.put(m);
        db.async(() -> store.put(m, before == null ? "GIVE" : "EXTEND", by.getName(), now));
        audit.record(by.getName(), "group.give", who.name(), g.name + (m.timed() ? " for " + Durations.format(m.expires() - now) : " forever") + (reason.isEmpty() ? "" : ": " + reason));
        Msg.ok(by, who.name() + " is in " + g.name + (m.timed() ? " for " + Durations.format(m.expires() - now) + "." : " forever."));
        Player p = Bukkit.getPlayer(who.uuid());
        if (p == null) return;
        apply(p);
        if (p != by && !aside) Msg.ok(p, m.timed() ? "You are in the group " + g.name + " for " + Durations.format(m.expires() - now) + "." : "You are in the group " + g.name + " now.");
    }

    private void take(CommandSender by, PlayerDirectory.Known who, GroupBook.Group g, String reason) {
        GroupBook.Member before = book.member(who.uuid(), g.name);
        if (before == null) {
            Msg.err(by, who.name() + " is not in " + g.name + (g.everyone ? " by name: everyone is in it." : "."));
            return;
        }
        if (!mayTouch(by, g)) return;
        book.take(who.uuid(), g.name);
        // Or it would be given right back.
        if (g.name.equals(OWNER_GROUP) && isOwner(who.name())) settings.reset("groups.owner");
        long now = now();
        String why = reason.length() > 100 ? reason.substring(0, 100) : reason;
        db.async(() -> store.take(before, "TAKE", by.getName(), why, now));
        audit.record(by.getName(), "group.take", who.name(), g.name + (why.isEmpty() ? "" : ": " + why));
        Msg.ok(by, who.name() + " is no longer in " + g.name + ".");
        Player p = Bukkit.getPlayer(who.uuid());
        if (p == null) return;
        apply(p);
        badge(p);
        if (p != by && !aside) Msg.info(p, "You are no longer in the group " + g.name + ".");
    }

    // ---- groups

    private void save(GroupBook.Group g) {
        int weight = g.weight;
        String prefix = g.prefix;
        String suffix = g.suffix;
        String parents = String.join(" ", g.parents);
        boolean everyone = g.everyone;
        long now = now();
        db.async(() -> store.save(g.name, weight, prefix, suffix, parents, everyone, now));
        applyAll();
    }

    private static Integer weight(String text) {
        if (!text.matches("\\d{1,6}")) return null;
        int n = Integer.parseInt(text);
        return n <= GroupBook.MAX_WEIGHT ? n : null;
    }

    private void create(CommandSender by, String[] args) {
        String name = args.length > 1 ? GroupBook.key(args[1]) : "";
        Integer weight = args.length > 2 ? weight(args[2]) : Integer.valueOf(0);
        if (!Names.isValid(name) || weight == null) {
            Msg.err(by, "Usage: /group create <name> [weight 0 to " + GroupBook.MAX_WEIGHT + "]. A name has letters, numbers, - and _.");
        } else if (book.group(name) != null) {
            Msg.err(by, "There is a group called " + name + " already.");
        } else {
            GroupBook.Group g = new GroupBook.Group(name, weight);
            if (!mayTouch(by, g)) return;
            book.add(g);
            save(g);
            audit.record(by.getName(), "group.create", name, "weight " + weight);
            Msg.ok(by, "Made the group " + name + ". Next: /group perm " + name + " allow <permission>, then /group give <player> " + name + " [30d].");
        }
    }

    private void delete(CommandSender by, GroupBook.Group g) {
        if (!mayTouch(by, g)) return;
        int in = book.in(g.name).size();
        if (!confirm.check(by.getName(), "delete " + g.name)) {
            Msg.info(by, "This deletes " + g.name + " and takes it from " + in + " members. Type it again within 30 seconds to confirm.");
            return;
        }
        book.remove(g);
        db.async(() -> store.delete(g.name));
        for (GroupBook.Group other : book.groups()) save(other);
        applyAll();
        audit.record(by.getName(), "group.delete", g.name, in + " members");
        Msg.ok(by, "Deleted " + g.name + ".");
    }

    private void set(CommandSender by, GroupBook.Group g, String[] args) {
        String what = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : "";
        String value = Lookup.rest(args, 3);
        if (!mayTouch(by, g)) return;
        switch (what) {
            case "weight" -> {
                Integer weight = weight(value);
                if (weight == null) {
                    Msg.err(by, "Use a number from 0 to " + GroupBook.MAX_WEIGHT + ".");
                    return;
                }
                g.weight = weight;
            }
            case "prefix", "suffix" -> {
                String text = value.replace("\"", "").replace('§', '&');
                if (text.length() > MAX_TEXT) {
                    Msg.err(by, "Use at most " + MAX_TEXT + " characters.");
                    return;
                }
                // A space at the end is easily lost while typing, and a prefix without one sticks to the name.
                if (what.equals("prefix")) g.prefix = text.isBlank() || text.equalsIgnoreCase("none") ? "" : text.strip() + " ";
                else g.suffix = text.isBlank() || text.equalsIgnoreCase("none") ? "" : " " + text.strip();
                if (!settings.get("chat.format").contains("{" + what + "}")) Msg.info(by, "To show it in chat, put {" + what + "} in the chat format: /settings set chat.format <format>.");
            }
            case "everyone" -> {
                if (!value.equalsIgnoreCase("on") && !value.equalsIgnoreCase("off")) {
                    Msg.err(by, "Use on or off.");
                    return;
                }
                g.everyone = value.equalsIgnoreCase("on");
            }
            default -> {
                help(by);
                return;
            }
        }
        save(g);
        audit.record(by.getName(), "group.set", g.name, what + " " + value);
        Msg.ok(by, "Saved: " + g.name + ", " + what + " " + (value.isEmpty() ? "none" : SocialRules.colour(value) + "§a") + ".");
    }

    private void parent(CommandSender by, GroupBook.Group g, String[] args) {
        String what = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : "";
        GroupBook.Group other = args.length > 3 ? book.group(args[3]) : null;
        if (other == null || !what.equals("add") && !what.equals("remove")) {
            Msg.err(by, "Usage: /group parent <group> add|remove <other group>");
            return;
        }
        if (!mayTouch(by, g) || !mayTouch(by, other)) return;
        if (what.equals("add") && !book.mayBuildOn(g, other)) {
            Msg.err(by, other.name + " builds on " + g.name + " already.");
            return;
        }
        if (!(what.equals("add") ? g.parents.add(other.name) : g.parents.remove(other.name))) {
            Msg.err(by, "Nothing to change.");
            return;
        }
        save(g);
        audit.record(by.getName(), "group.parent", g.name, what + " " + other.name);
        Msg.ok(by, what.equals("add") ? g.name + " now has everything " + other.name + " has." : g.name + " no longer builds on " + other.name + ".");
    }

    private void perm(CommandSender by, GroupBook.Group g, String[] args) {
        String what = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : "";
        String node = args.length > 3 ? GroupBook.key(args[3]) : "";
        String world = args.length > 4 ? args[4] : "";
        if (!Set.of("allow", "deny", "clear").contains(what) || !node.matches("(\\*|[a-z0-9_-]+(\\.[a-z0-9_-]+)*(\\.\\*)?)") || node.length() > 120) {
            Msg.err(by, "Usage: /group perm <group> allow|deny|clear <permission> [world]");
            return;
        }
        if (!world.isEmpty() && Bukkit.getWorld(world) == null && !what.equals("clear")) {
            Msg.err(by, "There is no world called " + world + ".");
            return;
        }
        if (!mayTouch(by, g) || !mayTouch(by, List.of(new GroupBook.Rule(node, "", true)))) return;
        if (what.equals("clear")) {
            if (g.remove(node, world) == null) {
                Msg.err(by, g.name + " has no rule for " + node + (world.isEmpty() ? "." : " in " + world + "."));
                return;
            }
            db.async(() -> store.remove(g.name, node, world));
        } else {
            GroupBook.Rule r = new GroupBook.Rule(node, world, what.equals("allow"));
            g.put(r);
            db.async(() -> store.put(g.name, r));
        }
        applyAll();
        audit.record(by.getName(), "group.perm", g.name, what + " " + node + (world.isEmpty() ? "" : " in " + world));
        boolean known = GroupBook.wild(node) || Bukkit.getPluginManager().getPermission(node) != null;
        Msg.ok(by, g.name + ": " + what + " " + node + (world.isEmpty() ? "." : " in " + world + ".") + (known || what.equals("clear") ? "" : " No plugin has announced this permission, so check the spelling."));
    }

    // ---- menu

    private MenuManager.Page groupsPage(Player p) {
        return MenuManager.paged("Groups", () -> {
            List<MenuManager.Entry> out = new ArrayList<>();
            for (GroupBook.Group g : book.groups()) {
                out.add(new MenuManager.Entry(Items.make(g.everyone ? Material.PAPER : Material.NAME_TAG, 1, "§b" + g.name, List.of(
                        "§7Weight " + g.weight + ", " + g.rules().size() + " permissions", g.everyone ? "§7Everyone is in it" : "§7" + book.in(g.name).size() + " members", "§eClick to see its members")),
                        e -> MenuManager.push(p, membersPage(p, g))));
            }
            return out;
        });
    }

    private MenuManager.Page membersPage(Player p, GroupBook.Group g) {
        return MenuManager.paged(g.name, () -> {
            List<MenuManager.Entry> out = new ArrayList<>();
            for (GroupBook.Member m : book.in(g.name)) {
                List<String> lore = new ArrayList<>();
                lore.add("§7" + (m.timed() ? Durations.format(m.expires() - now()) + " left" : "Forever"));
                lore.add("§7Given by " + m.by());
                if (!m.reason().isEmpty()) lore.add("§7" + m.reason());
                lore.add("§eShift-click to take the group away");
                out.add(new MenuManager.Entry(Items.make(Material.PLAYER_HEAD, 1, "§f" + m.name(), lore), e -> {
                    if (!e.isShiftClick()) return;
                    if (staff(p)) take(p, new PlayerDirectory.Known(m.uuid(), m.name()), g, "");
                    else Msg.err(p, "You don't have permission to do that.");
                    MenuManager.refresh(p);
                }));
            }
            return out;
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        Set<String> out = new LinkedHashSet<>();
        if (!staff(sender)) return List.of();
        boolean admin = sender.hasPermission(ADMIN);
        List<String> names = book.groups().stream().map(g -> g.name).toList();
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 1) {
            out.addAll(List.of("menu", "list", "info", "members", "player", "history", "check", "give", "take", "help"));
            if (admin) out.addAll(List.of("create", "delete", "set", "parent", "perm"));
        } else if (args.length == 2) {
            if (Set.of("give", "take", "player", "history", "check").contains(sub)) out.addAll(sender instanceof Player p ? Lookup.visibleTo(p) : Lookup.onlineNames());
            else if (!sub.equals("create")) out.addAll(names);
        } else if (args.length == 3) {
            switch (sub) {
                case "give", "take" -> out.addAll(names);
                case "set" -> out.addAll(List.of("weight", "prefix", "suffix", "everyone"));
                case "parent" -> out.addAll(List.of("add", "remove"));
                case "perm" -> out.addAll(List.of("allow", "deny", "clear"));
                case "check" -> out.addAll(nodes(args[2]));
                default -> { }
            }
        } else if (args.length == 4) {
            switch (sub) {
                case "give" -> out.addAll(List.of("1d", "7d", "30d", "90d", "forever"));
                case "parent" -> out.addAll(names);
                case "set" -> { if (args[2].equalsIgnoreCase("everyone")) out.addAll(List.of("on", "off")); }
                case "perm" -> {
                    GroupBook.Group g = book.group(args[1]);
                    if (args[2].equalsIgnoreCase("clear") && g != null) for (GroupBook.Rule r : g.rules()) out.add(r.node());
                    else out.addAll(nodes(args[3]));
                }
                default -> { }
            }
        } else if (args.length == 5 && sub.equals("perm")) {
            for (World w : Bukkit.getWorlds()) out.add(w.getName());
        }
        return Lookup.matching(out, args);
    }

    /** Permissions the server knows that start with what was typed; not all of them at once. */
    private static List<String> nodes(String typed) {
        Set<String> out = new TreeSet<>();
        for (Permission perm : Bukkit.getPluginManager().getPermissions()) {
            if (!perm.getName().startsWith(HOLDER) && perm.getName().toLowerCase(Locale.ROOT).startsWith(typed.toLowerCase(Locale.ROOT))) out.add(perm.getName());
        }
        return out.stream().limit(100).toList();
    }
}
