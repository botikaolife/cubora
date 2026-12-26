package com.mcserver.discordbot.game.login;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.login.LoginRules.Known;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The {@code login} module: on a server that does not check Minecraft accounts, a name belongs to who knows its password.
 * The first time they type {@code /register <password>}, then {@code /login <password>} at every join. Until then
 * {@link Waiting} holds everything back. An operator can register like everyone, but what the name was allowed to do
 * comes back only once the owner says so, or anybody could be first and become an operator. Where accounts are checked nobody has to log in, but a password can be
 * chosen for later.
 *
 * <p>Addresses count for nothing here: behind a tunnel such as playit.gg everyone, also the owner, seems to have the same.
 */
public final class LoginModule implements Listener, CommandExecutor, TabCompleter {

    public static final String CODE = "cubora.login.code";
    private static final String HELD = "cubora-until-logged-in";
    private static final Set<String> ALLOWED = Set.of("login", "register");
    private static final long CHANGE_SECONDS = 120;
    private static final long ARRIVING_SECONDS = 600;
    private static final int LOOK_SECONDS = 10;

    private enum Step { CODE, NEW, AGAIN, ENTER }

    /** What was found out about a name before the player is in the world. {@code guest} is false when someone else checked the account. */
    private record Arrival(boolean guest, LoginStore.Entry entry, boolean needsCode, boolean special, int rights, long at) { }

    /** Someone who types a password: a guest who may do nothing else, or a player who changes theirs. */
    private static final class Typist {
        final String name;
        final String key;
        final UUID uuid;
        final boolean guest;
        final LoginStore.Entry entry;
        final long until;
        volatile Step step;
        String first;
        boolean busy;
        /** More may be done with this name than with others, and nobody has a password for it yet. */
        boolean special;
        /** See {@link LoginStore#rights(String)}. */
        int rights;
        PermissionAttachment held;
        Component joinMessage;

        Typist(Player p, boolean guest, LoginStore.Entry entry, Step step, long until) {
            this.name = p.getName();
            this.key = LoginRules.key(name);
            this.uuid = p.getUniqueId();
            this.guest = guest;
            this.entry = entry;
            this.step = step;
            this.until = until;
        }
    }

    private static final Map<UUID, Typist> GUESTS = new ConcurrentHashMap<>();
    /** Logged in, but the owner has not said yet that the name may do more than others. */
    private static final Map<UUID, PermissionAttachment> UNPROVEN = new ConcurrentHashMap<>();

    private final Plugin plugin;
    private final Database db;
    private final SettingsService settings;
    private final AuditLog audit;
    private final LoginStore store;
    private final Waiting waiting = new Waiting();
    private final Tries tries = new Tries();
    private final Codes codes = new Codes();
    private final ConsoleFilter filter = new ConsoleFilter(name -> GUESTS.values().stream().anyMatch(g -> g.name.equals(name)));
    private final Map<UUID, Arrival> arriving = new ConcurrentHashMap<>();
    private final Map<UUID, Typist> changing = new ConcurrentHashMap<>();
    private ExecutorService hasher;
    private BukkitTask timer;
    private int heldCount = -1;

    public LoginModule(Plugin plugin, Database db, SettingsService settings, AuditLog audit) {
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        this.audit = audit;
        this.store = new LoginStore(db);
    }

    /** Whether someone is on the server but has not logged in yet. Safe on any thread; false for everyone while the module is off. */
    public static boolean waiting(Player p) {
        return GUESTS.containsKey(p.getUniqueId());
    }

    /** Whether someone has to wait for the rights their name had: the owner has not said yet that it is them. */
    public static boolean unproven(UUID player) {
        return UNPROVEN.containsKey(player);
    }

    public List<Listener> listeners() {
        return List.of(this, waiting);
    }

    public void start() {
        // One at a time: making a hash keeps a processor busy, and many at once must not slow the game down.
        hasher = Executors.newSingleThreadExecutor(work -> {
            Thread thread = new Thread(work, "Cubora-Login");
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY);
            return thread;
        });
        filter.attach();
        timer = Bukkit.getScheduler().runTaskTimer(plugin, this::second, 20L, 20L);
        if (Bukkit.getOnlineMode()) return;
        for (Player p : Bukkit.getOnlinePlayers()) Msg.info(p, "This server has password login now. Type /password to choose yours, before someone else does it with your name.");
    }

    public void stop() {
        timer.cancel();
        for (Typist g : List.copyOf(GUESTS.values())) {
            Player p = Bukkit.getPlayer(g.uuid);
            GUESTS.remove(g.uuid);
            if (p != null) release(p, g);
        }
        UNPROVEN.forEach((u, held) -> held.remove());
        UNPROVEN.clear();
        arriving.clear();
        changing.clear();
        filter.detach();
        hasher.shutdown();
        Bukkit.getPluginManager().removePermission(HELD);
        heldCount = -1;
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    // ---- the door

    private record Look(List<Known> trusted, Set<UUID> operators, boolean taken) { }

    /** Not on the main thread. First of all listeners, because it can change which account a name is. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent e) {
        long now = now();
        arriving.values().removeIf(a -> a.at() < now - ARRIVING_SECONDS);
        String name = e.getName();
        UUID given = e.getUniqueId();
        // A real account, or one that a proxy or Floodgate vouches for.
        if (Bukkit.getOnlineMode() || !given.equals(LoginRules.offlineId(name))) {
            arriving.put(given, new Arrival(false, null, false, false, LoginStore.ALL, now));
            return;
        }
        try {
            String key = LoginRules.key(name);
            Look look = Bukkit.getScheduler().callSyncMethod(plugin, () -> look(name)).get(LOOK_SECONDS, TimeUnit.SECONDS);
            if (look.taken()) { // otherwise anyone could throw a player out by joining with their name
                refuse(e, "Someone with this name is playing already.");
                return;
            }
            long wait = tries.wait(key, now);
            if (wait > 0 && !codes.waits(key, now)) {
                refuse(e, "Too many wrong passwords for this name. Try again in " + Durations.format(wait) + ", or ask the owner of the server for a code.");
                return;
            }
            LoginStore.Entry entry = store.find(name);
            List<Known> known = new ArrayList<>(look.trusted());
            known.addAll(store.seen(name));
            Known before = entry != null ? new Known(entry.uuid(), entry.name()) : LoginRules.before(name, known);
            if (before != null && !before.name().equals(name)) {
                refuse(e, "On this server the name is written " + before.name() + ". Join with exactly that name.");
                return;
            }
            UUID uuid = before == null ? given : before.uuid();
            if (!uuid.equals(given)) e.setPlayerProfile(Bukkit.createProfile(uuid, name));
            // While the name has to wait only the code counts, or a waiting code would let others go on guessing.
            boolean needsCode = wait > 0 || entry == null && before != null && settings.getBoolean("login.code-for-known");
            boolean special = entry == null && (look.operators().contains(uuid) || store.hasGroup(uuid));
            arriving.put(uuid, new Arrival(true, entry, needsCode, special, entry == null ? LoginStore.ALL : store.rights(key), now));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            refuse(e, "Please try again.");
        } catch (Exception ex) { // the door stays shut when it is not known who may come in
            plugin.getLogger().warning("Could not look up the password of " + name + ": " + ex);
            refuse(e, "Please try again.");
        }
    }

    /** Main thread. */
    private static Look look(String name) {
        List<Known> trusted = new ArrayList<>();
        Set<UUID> operators = new HashSet<>();
        for (OfflinePlayer o : Bukkit.getOperators()) {
            operators.add(o.getUniqueId());
            if (o.getName() != null) trusted.add(new Known(o.getUniqueId(), o.getName()));
        }
        for (OfflinePlayer o : Bukkit.getWhitelistedPlayers()) if (o.getName() != null) trusted.add(new Known(o.getUniqueId(), o.getName()));
        trusted.removeIf(k -> !k.name().equalsIgnoreCase(name));
        return new Look(trusted, operators, Bukkit.getOnlinePlayers().stream().anyMatch(p -> p.getName().equalsIgnoreCase(name) && !waiting(p)));
    }

    private static void refuse(AsyncPlayerPreLoginEvent e, String why) {
        e.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, Component.text(Msg.tr(null, why)));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Arrival a = arriving.remove(p.getUniqueId());
        if (a == null) {
            if (Bukkit.getOnlineMode()) return;
            // Came through the door before this was switched on.
            GUESTS.put(p.getUniqueId(), new Typist(p, true, null, Step.CODE, 0));
        } else if (a.guest()) {
            Step step = a.needsCode() ? Step.CODE : a.entry() != null ? Step.ENTER : Step.NEW;
            Typist g = new Typist(p, true, a.entry(), step, now() + settings.getInt("login.seconds"));
            g.special = a.special();
            g.rights = a.rights();
            GUESTS.put(p.getUniqueId(), g);
        } else if (Bukkit.getOnlineMode()) {
            Tasks.db(plugin, db, () -> store.find(p.getName()) == null, none -> {
                if (Boolean.TRUE.equals(none) && p.isOnline()) Msg.info(p, "You can choose a password for this server with /password. It counts when Minecraft accounts are not checked any more.");
            });
        }
    }

    /** The others hear of it once it is certain who came. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onJoinMessage(PlayerJoinEvent e) {
        Typist g = GUESTS.get(e.getPlayer().getUniqueId());
        if (g == null) return;
        g.joinMessage = e.joinMessage();
        e.joinMessage(null);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onArrived(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Typist g = GUESTS.get(p.getUniqueId());
        if (g == null) return;
        g.held = p.addAttachment(plugin);
        g.held.setPermission(heldBack(), true);
        p.updateCommands();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (GUESTS.get(p.getUniqueId()) != g || !p.isOnline()) return;
            if (g.until == 0) p.kick(Component.text(Msg.tr(p, "Please join again.")));
            else ask(p, g);
        }, 10L); // after the lobby has brought them there
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onQuit(PlayerQuitEvent e) {
        changing.remove(e.getPlayer().getUniqueId());
        UNPROVEN.remove(e.getPlayer().getUniqueId());
        Typist g = GUESTS.remove(e.getPlayer().getUniqueId());
        if (g == null) return;
        e.quitMessage(null);
        release(e.getPlayer(), g);
    }

    /** A permission that takes away all that not everyone has, so nothing for staff is shown to somebody who only has their name. */
    private Permission heldBack() {
        var manager = Bukkit.getPluginManager();
        Permission held = manager.getPermission(HELD);
        int count = manager.getPermissions().size();
        if (held != null && count == heldCount) return held;
        if (held != null) manager.removePermission(held);
        // Taking away a permission that contains others takes those too. The last word counts, so what everyone has comes last.
        Map<String, Boolean> children = new LinkedHashMap<>();
        List<Permission> all = new ArrayList<>(manager.getPermissions());
        all.sort(Comparator.comparingInt(one -> one.getDefault() == PermissionDefault.TRUE ? 2 : one.getChildren().isEmpty() ? 1 : 0));
        for (Permission one : all) children.put(one.getName(), one.getDefault() == PermissionDefault.TRUE);
        held = new Permission(HELD, "Given until someone has logged in", PermissionDefault.FALSE, children);
        manager.addPermission(held);
        heldCount = manager.getPermissions().size();
        return held;
    }

    private void release(Player p, Typist g) {
        if (g.held != null) p.removeAttachment(g.held);
    }

    private void enter(Player p, Typist g) {
        GUESTS.remove(g.uuid);
        if (g.rights != LoginStore.ALL && !p.isOp()) {
            UNPROVEN.put(g.uuid, g.held); // stays until the owner says that it is them
            g.held = null;
        } else if (g.rights != LoginStore.ALL) prove(p, g.rights); // made an operator meanwhile
        release(p, g);
        p.clearTitle();
        p.sendActionBar(Component.empty());
        p.updateCommands();
        int wrong = tries.clear(g.key);
        Msg.ok(p, "You are logged in. Have fun!");
        if (wrong > 0) Msg.info(p, "Wrong passwords typed for your name since last time: " + wrong + ". If that was not you, choose a longer one with /password.");
        if (unproven(g.uuid)) sayUnproven(p);
        if (g.joinMessage != null) Bukkit.getServer().sendMessage(g.joinMessage);
        Bukkit.getPluginManager().callEvent(new LoggedInEvent(p));
    }

    private static void sayUnproven(Player p) {
        Msg.info(p, "This name had special rights before it had a password. They wait until the owner makes you an operator again: in the launcher under Players, or with op " + p.getName()
                + " in the console. A code from there works too: /login <code>.");
    }

    /** The owner has said that this really is the player the name belongs to. */
    private void prove(Player p, int rights) {
        PermissionAttachment held = UNPROVEN.remove(p.getUniqueId());
        if (held != null) held.remove();
        String key = LoginRules.key(p.getName());
        db.async(() -> store.rights(key, LoginStore.ALL));
        if (rights == LoginStore.OPERATOR && !p.isOp()) p.setOp(true);
        audit.record("console", "login.rights", p.getName(), "");
        p.updateCommands();
        Msg.ok(p, "Your special rights are back.");
    }

    // ---- once a second

    private void second() {
        long now = now();
        changing.values().removeIf(c -> c.until < now && !c.busy);
        for (UUID u : UNPROVEN.keySet()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && p.isOp()) prove(p, LoginStore.OPERATOR); // the owner did that just now
        }
        for (Typist g : List.copyOf(GUESTS.values())) {
            Player p = Bukkit.getPlayer(g.uuid);
            if (p == null || g.until == 0) continue;
            if (g.until <= now) {
                p.kick(Component.text(Msg.tr(p, "You did not log in in time. Join again to try once more.")));
                continue;
            }
            p.sendActionBar(text("§e" + Msg.tr(p, hint(g.step)) + " §7(" + (g.until - now) + ")"));
        }
    }

    private static String hint(Step step) {
        return switch (step) {
            case CODE -> "Type /login <code>";
            case NEW, AGAIN -> "Type /register <password>";
            case ENTER -> "Type /login <password>";
        };
    }

    private static Component text(String legacy) {
        return LegacyComponentSerializer.legacySection().deserialize(legacy);
    }

    /** Says what to type now. */
    private void ask(Player p, Typist t) {
        if (t.guest) {
            p.showTitle(Title.title(text("§b" + Msg.tr(p, "Welcome!")), text("§7" + Msg.tr(p, hint(t.step))),
                    Title.Times.times(Duration.ZERO, Duration.ofSeconds(6), Duration.ofSeconds(1))));
        }
        switch (t.step) {
            case CODE -> Msg.info(p, "This name needs a code first. The owner gets one in the launcher under Players, or with /password code " + t.name + " in the console. Then type /login <code>.");
            case NEW -> Msg.info(p, t.guest ? "Choose a password: /register <password>. Nobody else sees it. Take one that you use nowhere else."
                    : "Type your new password in chat. Nobody else sees it. Take one that you use nowhere else.");
            case AGAIN -> Msg.info(p, "Type the same password again.");
            case ENTER -> Msg.info(p, t.guest ? "Welcome back! Type /login <password>. Forgotten? Ask the owner of the server for a code and type /login <code>."
                    : "Type your old password in chat, or cancel.");
        }
    }

    // ---- typing

    private Typist typist(Player p) {
        Typist g = GUESTS.get(p.getUniqueId());
        return g != null ? g : changing.get(p.getUniqueId());
    }

    /**
     * Deprecated, but it comes before the newer event. Whoever listens to either, such as other chat plugins, only gets a
     * message that is already cancelled and empty.
     */
    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.LOWEST)
    public void onOldChat(AsyncPlayerChatEvent e) {
        Typist t = typist(e.getPlayer());
        if (t == null) return;
        boolean fresh = !e.isCancelled();
        String typed = e.getMessage();
        e.setCancelled(true);
        e.setMessage("…");
        if (fresh) Tasks.sync(plugin, () -> chatted(e.getPlayer(), typed));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent e) {
        if (typist(e.getPlayer()) == null) return;
        boolean fresh = !e.isCancelled();
        String typed = PlainTextComponentSerializer.plainText().serialize(e.message());
        e.setCancelled(true);
        e.message(Component.text("…"));
        if (fresh) Tasks.sync(plugin, () -> chatted(e.getPlayer(), typed));
    }

    /** The only commands before logging in. What was typed is taken out before anyone else can write it down. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        boolean login = LoginRules.isLoginCommand(e.getMessage());
        if (!waiting(p)) {
            if (!login) return;
            String code = LoginRules.typed(e.getMessage());
            e.setMessage("/login");
            if (code.isEmpty() || !unproven(p.getUniqueId())) return;
            e.setCancelled(true);
            proof(p, code);
            return;
        }
        String line = e.getMessage();
        e.setCancelled(true);
        e.setMessage("/login");
        if (!login) Msg.err(p, "Log in first.");
        if (login) command(p, line);
        else ask(p, GUESTS.get(p.getUniqueId()));
    }

    /** {@code /login} or {@code /register} of somebody who is not logged in, with or without the slash. */
    private void command(Player p, String line) {
        Typist t = GUESTS.get(p.getUniqueId());
        if (t == null) return;
        String typed = LoginRules.typed(line);
        boolean register = LoginRules.isRegister(line);
        if (typed.isEmpty()) ask(p, t);
        else if (register && t.step == Step.ENTER) Msg.err(p, "This name has a password already. Type /login <password>.");
        // A code that waits is typed with /login too, also by who has no password yet.
        else if (!register && t.step == Step.NEW && !codes.matches(t.key, typed, now())) Msg.err(p, "You have no password here yet. The first time it is /register <password>.");
        else if (register && t.step == Step.NEW && typed.contains(" ")) {
            Msg.err(p, "Use one word as your password, without spaces: /register <password>.");
        } else typed(p, typed);
    }

    /** In the chat only a known password counts: a "hello" of somebody new must not become theirs. */
    private void chatted(Player p, String text) {
        Typist t = GUESTS.get(p.getUniqueId());
        if (t == null) typed(p, text);
        else if (LoginRules.isLoginCommand(text)) command(p, text);
        else if (t.step == Step.NEW) ask(p, t);
        else typed(p, text);
    }

    /** The code of the owner, typed by who is logged in and waits for their rights. */
    private void proof(Player p, String code) {
        String key = LoginRules.key(p.getName());
        long now = now();
        if (tries.wait(key, now) > 0) Msg.err(p, "Too many wrong passwords. Try again in " + Durations.format(tries.wait(key, now)) + ".");
        else if (!codes.matches(key, code, now)) {
            tries.wrong(key, (int) settings.getInt("login.tries"), now);
            Msg.err(p, "That is not the code, or it is too old.");
        } else {
            codes.used(key);
            Tasks.db(plugin, db, () -> store.rights(key), rights -> {
                if (rights != null && p.isOnline() && unproven(p.getUniqueId())) prove(p, rights);
            });
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCommandList(PlayerCommandSendEvent e) {
        if (waiting(e.getPlayer())) e.getCommands().retainAll(ALLOWED);
    }

    private void typed(Player p, String raw) {
        Typist t = typist(p);
        String text = raw.strip();
        if (t == null || t.busy || t.until == 0 || !p.isOnline() || text.isEmpty()) return;
        long now = now();
        if (!t.guest && text.equalsIgnoreCase("cancel")) {
            changing.remove(t.uuid);
            Msg.info(p, "Nothing was changed.");
            return;
        }
        switch (t.step) {
            case CODE -> {
                if (codes.matches(t.key, text, now)) proven(p, t);
                else wrong(p, t, "That is not the code, or it is too old.");
            }
            case ENTER -> {
                if (codes.matches(t.key, text, now)) {
                    proven(p, t);
                    return;
                }
                hash(p, t, () -> PasswordHash.matches(text, t.entry.hash()), right -> {
                    if (!right) wrong(p, t, "Wrong password.");
                    else if (t.guest) enter(p, t);
                    else next(p, t, Step.NEW);
                });
            }
            case NEW -> {
                if (t.guest && codes.matches(t.key, text, now)) { // typed the code though none was needed
                    t.special = false;
                    t.rights = LoginStore.ALL;
                    ask(p, t);
                    return;
                }
                String problem = LoginRules.problem(text, t.name, (int) settings.getInt("login.min-length"));
                if (problem != null) {
                    Msg.err(p, problem);
                    return;
                }
                if (t.guest) {
                    save(p, t, text, now);
                    return;
                }
                t.first = text;
                next(p, t, Step.AGAIN);
            }
            case AGAIN -> {
                boolean same = text.equals(t.first);
                t.first = null;
                if (!same) {
                    Msg.err(p, "That was not the same.");
                    next(p, t, Step.NEW);
                    return;
                }
                save(p, t, text, now);
            }
        }
    }

    /** The code of the owner says who this is, so the name keeps all it had. */
    private void proven(Player p, Typist t) {
        t.special = false;
        if (t.rights == LoginStore.OPERATOR) p.setOp(true);
        t.rights = LoginStore.ALL;
        next(p, t, Step.NEW);
    }

    private void save(Player p, Typist t, String password, long now) {
        // Whoever comes first with the name of an operator gets the name, but not the rights.
        if (t.special) {
            t.rights = p.isOp() ? LoginStore.OPERATOR : LoginStore.GROUP;
            t.special = false;
            if (p.isOp()) p.setOp(false);
        }
        int rights = t.rights;
        hash(p, t, () -> {
            store.save(new LoginStore.Entry(t.name, t.uuid, PasswordHash.make(password)), now);
            store.rights(t.key, rights);
            return true;
        }, saved -> {
            codes.used(t.key);
            changing.remove(t.uuid);
            Msg.ok(p, t.guest ? "Your password is saved. Next time: /login <password>." : "Your password is saved.");
            if (t.guest) enter(p, t);
        });
    }

    private void next(Player p, Typist t, Step step) {
        t.step = step;
        ask(p, t);
    }

    /** Works on a hash away from the main thread, then goes on there if the player is still typing. */
    private <T> void hash(Player p, Typist t, Supplier<T> work, Consumer<T> then) {
        t.busy = true;
        try {
            hasher.execute(() -> {
                T result;
                try {
                    result = work.get();
                } catch (RuntimeException ex) {
                    plugin.getLogger().warning("Could not work on the password of " + t.name + ": " + ex);
                    result = null;
                }
                T done = result;
                Tasks.sync(plugin, () -> {
                    t.busy = false;
                    if (typist(p) != t || !p.isOnline()) return;
                    if (done == null) Msg.err(p, "Something went wrong. Please try again.");
                    else then.accept(done);
                });
            });
        } catch (RejectedExecutionException stopping) {
            t.busy = false;
        }
    }

    private void wrong(Player p, Typist t, String why) {
        long now = now();
        if (!tries.wrong(t.key, (int) settings.getInt("login.tries"), now)) {
            Msg.err(p, why);
            return;
        }
        plugin.getLogger().warning("Too many wrong passwords for " + t.name + ".");
        if (t.guest) {
            p.kick(Component.text(Msg.tr(p, "Too many wrong passwords. Try again in " + Durations.format(tries.wait(t.key, now)) + ".")));
        } else {
            changing.remove(t.uuid);
            Msg.err(p, "Too many wrong passwords. Nothing was changed.");
        }
    }

    // ---- /login and /password

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("login")) { // guests never get here
            Msg.info(sender, sender instanceof Player ? "You are logged in. /password changes your password." : "Players type this in the game.");
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("code")) {
            code(sender, args);
            return true;
        }
        if (!(sender instanceof Player p)) {
            Msg.info(sender, "/password code <player> makes a code with which a player can choose a new password.");
            return true;
        }
        if (args.length > 0) {
            Msg.err(p, "Only type /password. You are then asked for the rest, so that nobody sees it.");
            return true;
        }
        if (tries.wait(LoginRules.key(p.getName()), now()) > 0) {
            Msg.err(p, "Too many wrong passwords. Try again in " + Durations.format(tries.wait(LoginRules.key(p.getName()), now())) + ".");
            return true;
        }
        Tasks.db(plugin, db, () -> java.util.Optional.ofNullable(store.find(p.getName())), found -> {
            if (found == null || !p.isOnline() || waiting(p)) return;
            LoginStore.Entry entry = found.orElse(null);
            // Somebody else may have chosen this name while accounts were not checked.
            Step step = entry == null ? Step.NEW : entry.uuid().equals(p.getUniqueId()) ? Step.ENTER : Step.CODE;
            Typist t = new Typist(p, false, entry, step, now() + CHANGE_SECONDS);
            changing.put(p.getUniqueId(), t);
            ask(p, t);
        });
        return true;
    }

    /** The launcher reads the console's answer, so its two forms stay as they are. */
    private void code(CommandSender sender, String[] args) {
        if (!sender.hasPermission(CODE)) {
            Msg.err(sender, "You don't have permission.");
            return;
        }
        boolean console = !(sender instanceof Player);
        if (args.length != 2 || !args[1].matches("\\.?[A-Za-z0-9_]{1,16}")) {
            if (console) sender.sendMessage("Cubora login failed: That is not a Minecraft name.");
            else Msg.info(sender, "/password code <player>");
            return;
        }
        String name = args[1];
        if (!console && !sender.isOp() && Bukkit.getOperators().stream().anyMatch(o -> name.equalsIgnoreCase(o.getName()))) {
            Msg.err(sender, "Only an operator can do that for an operator.");
            return;
        }
        String code = codes.make(LoginRules.key(name), now());
        audit.record(console ? "console" : sender.getName(), "login.code", name, "");
        if (console) sender.sendMessage("Cubora login code for " + name + ": " + code);
        else Msg.ok(sender, "The code for " + name + " is " + code + ". It works once, for an hour. Send it only to them: with it they choose a new password.");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!command.getName().equalsIgnoreCase("password") || !sender.hasPermission(CODE)) return List.of();
        if (args.length == 1) return Lookup.matching(List.of("code"), args);
        return args.length == 2 && args[0].toLowerCase(Locale.ROOT).equals("code")
                ? Lookup.matching(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args) : List.of();
    }
}
