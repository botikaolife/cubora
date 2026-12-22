package com.mcserver.discordbot.game.roleplay;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.roleplay.RoleplayStore.Status;
import com.mcserver.discordbot.game.util.Confirm;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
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
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * The {@code roleplay} module: characters, and chat spoken by them to the players nearby. {@code /ooc} and
 * {@code /emote} go through the server's normal chat, so mutes, the chat filter, ignore lists and the Discord bridge
 * treat them like any other message.
 */
public final class RoleplayModule implements Listener, CommandExecutor, TabCompleter {

    public static final String ADMIN = "minecord.roleplay.admin";
    private static final int AGE = 20;
    private static final int BIO = 300;

    private enum Mode { OOC, EMOTE }

    private final Plugin plugin;
    private final Database db;
    private final SettingsService settings;
    private final RoleplayStore store;
    private final PlayerDirectory directory;
    private final AuditLog audit;
    private final Confirm confirm = new Confirm();
    /** The character each online player plays; read by the chat thread. */
    private final Map<UUID, RoleplayStore.Character> playing = new ConcurrentHashMap<>();
    /** How the message this thread is sending right now should be shown. */
    private final ThreadLocal<Mode> mode = new ThreadLocal<>();

    public RoleplayModule(Plugin plugin, Database db, SettingsService settings, RoleplayStore store, PlayerDirectory directory, AuditLog audit) {
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        this.store = store;
        this.directory = directory;
        this.audit = audit;
    }

    public void start() {
        for (Player p : Bukkit.getOnlinePlayers()) load(p.getUniqueId());
    }

    public void stop() {
        playing.clear();
        confirm.clear();
    }

    private void load(UUID uuid) {
        Tasks.db(plugin, db, () -> java.util.Optional.ofNullable(store.active(uuid)), c -> {
            if (c == null || Bukkit.getPlayer(uuid) == null) return;
            if (c.isPresent()) playing.put(uuid, c.get());
            else playing.remove(uuid);
        });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        load(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        playing.remove(e.getPlayer().getUniqueId());
    }

    private String nameOf(Player p) {
        RoleplayStore.Character c = playing.get(p.getUniqueId());
        return c == null ? p.getName() : c.name();
    }

    /** True while /ooc or /emote is speaking through the chat, on this thread. */
    public boolean speaking() {
        return mode.get() != null;
    }

    // ---- chat

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        Mode how = mode.get();
        if (how == null && !settings.getBoolean("roleplay.chat")) return;
        Player p = e.getPlayer();
        String account = p.getName();
        String character = nameOf(p);
        if (how != Mode.OOC) {
            Location here = p.getLocation();
            double max = Math.pow(settings.getInt("roleplay.local-radius"), 2);
            e.viewers().removeIf(v -> v instanceof Player to && !near(to, here, max));
        }
        e.renderer((source, display, message, viewer) -> {
            Component text = Component.text(PlainTextComponentSerializer.plainText().serialize(message));
            if (how == Mode.OOC) return Component.text("[OOC] " + account + ": ", NamedTextColor.GRAY).append(text);
            // The console sees who is behind the character.
            String name = viewer instanceof Player || character.equals(account) ? character : character + " (" + account + ")";
            if (how == Mode.EMOTE) return Component.text("* " + name + " ", NamedTextColor.LIGHT_PURPLE).append(text);
            return Component.text(name, NamedTextColor.GOLD).append(Component.text(": ", NamedTextColor.GRAY)).append(text.color(NamedTextColor.WHITE));
        });
    }

    private static boolean near(Player to, Location here, double max) {
        Location at = to.getLocation();
        return at.getWorld() == here.getWorld() && at.distanceSquared(here) <= max;
    }

    private void say(Player p, Mode how, String text) {
        String line = text.replaceFirst("^/+", "").strip(); // Player.chat would run a leading slash as a command
        if (line.isEmpty()) {
            Msg.info(p, how == Mode.OOC ? "Usage: /ooc <message>" : "Usage: /emote <what your character does>");
            return;
        }
        mode.set(how);
        try {
            p.chat(line);
        } finally {
            mode.remove();
        }
    }

    private void roll(Player p, String[] args) {
        RoleplayRules.Dice dice = args.length > 1 ? null : RoleplayRules.dice(args.length == 0 ? null : args[0]);
        if (dice == null) {
            Msg.err(p, "Usage: /roll [dice], like d20 or 2d6. Up to 20 dice with 1000 sides.");
            return;
        }
        int[] rolled = RoleplayRules.roll(dice, n -> ThreadLocalRandom.current().nextInt(n));
        int sum = Arrays.stream(rolled).sum();
        String each = rolled.length == 1 ? "" : " (" + Arrays.stream(rolled).mapToObj(String::valueOf).collect(Collectors.joining(" + ")) + ")";
        String line = "§d* " + nameOf(p) + " rolls " + dice + ": §f" + sum + "§7" + each;
        double max = Math.pow(settings.getInt("roleplay.local-radius"), 2);
        for (Player to : p.getWorld().getPlayers()) if (near(to, p.getLocation(), max)) Msg.raw(to, line);
    }

    // ---- commands

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        if (name.equals("character") && args.length > 0 && args[0].equalsIgnoreCase("clear")) {
            clear(sender, args);
            return true;
        }
        if (!(sender instanceof Player p)) {
            Msg.err(sender, "Only players have a character. Staff can use /character clear <player> <name>.");
            return true;
        }
        switch (name) {
            case "ooc" -> say(p, Mode.OOC, String.join(" ", args));
            case "emote" -> {
                if (settings.getBoolean("roleplay.emotes")) say(p, Mode.EMOTE, String.join(" ", args));
                else Msg.err(p, "Emotes are turned off on this server.");
            }
            case "roll" -> {
                if (settings.getBoolean("roleplay.dice")) roll(p, args);
                else Msg.err(p, "Dice are turned off on this server.");
            }
            default -> character(p, args);
        }
        return true;
    }

    private void character(Player p, String[] args) {
        UUID uuid = p.getUniqueId();
        String sub = args.length == 0 ? "view" : args[0].toLowerCase(Locale.ROOT);
        String rest = Lookup.rest(args, 1);
        switch (sub) {
            case "view", "who" -> {
                Player who = rest.isEmpty() ? p : Bukkit.getPlayerExact(rest);
                RoleplayStore.Character c = who == null || !p.canSee(who) ? null : playing.get(who.getUniqueId());
                if (c != null) show(p, c, who.getName());
                else if (who == p) Msg.info(p, "You play no character. Make one with /character create <name>.");
                else Msg.err(p, "Nobody online by that name plays a character.");
            }
            case "list" -> Tasks.db(plugin, db, () -> store.of(uuid), all -> {
                if (all == null) Msg.err(p, "Could not load your characters (database error).");
                else if (all.isEmpty()) Msg.info(p, "You have no characters. Make one with /character create <name>.");
                else for (RoleplayStore.Character c : all) Msg.raw(p, (c.active() ? "§a> " : "§7") + c.name());
            });
            case "create" -> {
                String name = name(p, rest);
                if (name != null) change(p, () -> store.create(uuid, name, settings.getInt("roleplay.max-characters"), Instant.now().getEpochSecond()), "You now play " + name + ". Add /character set bio <text>.");
            }
            case "use" -> {
                if (rest.isEmpty()) Msg.info(p, "Usage: /character use <name|none>");
                else if (rest.equalsIgnoreCase("none")) change(p, () -> store.use(uuid, null), "You play no character now.");
                else change(p, () -> store.use(uuid, rest), "You now play " + rest + ".");
            }
            case "set" -> set(p, args);
            case "delete" -> {
                if (rest.isEmpty()) Msg.info(p, "Usage: /character delete <name>");
                else if (!confirm.check(uuid, "delete " + rest.toLowerCase(Locale.ROOT))) Msg.info(p, "This deletes " + rest + " for good. Type it again within 30 seconds to confirm.");
                else change(p, () -> store.delete(uuid, rest), rest + " is deleted.");
            }
            default -> Msg.info(p, "/character create <name> | use <name|none> | set name|age|bio <text> | list | view [player] | delete <name>");
        }
    }

    private static String name(CommandSender to, String raw) {
        if (RoleplayRules.validName(raw)) return raw;
        Msg.err(to, "A character name has 3 to 24 letters; spaces, ' and - may be inside it.");
        return null;
    }

    private void set(Player p, String[] args) {
        UUID uuid = p.getUniqueId();
        String field = args.length > 2 ? args[1].toLowerCase(Locale.ROOT) : "";
        String text = Lookup.rest(args, 2);
        switch (field) {
            case "name" -> {
                String name = name(p, text);
                if (name != null) change(p, () -> store.rename(uuid, name), "Your character is now called " + name + ".");
            }
            case "age" -> change(p, () -> store.age(uuid, RoleplayRules.clean(text, AGE)), "Saved.");
            case "bio" -> change(p, () -> store.bio(uuid, RoleplayRules.clean(text, BIO)), "Saved.");
            default -> Msg.info(p, "Usage: /character set name|age|bio <text>");
        }
    }

    private void change(Player p, Supplier<Status> work, String done) {
        Tasks.db(plugin, db, work, r -> {
            if (r == null) Msg.err(p, "Could not save that (database error).");
            else switch (r) {
                case OK -> {
                    Msg.ok(p, done);
                    load(p.getUniqueId());
                }
                case TAKEN -> Msg.err(p, "Another character or player has that name.");
                case LIMIT -> Msg.err(p, "You can have " + settings.getInt("roleplay.max-characters") + " characters. Delete one first.");
                default -> Msg.err(p, "You have no such character, or play none right now. See /character list.");
            }
        });
    }

    private static void show(Player to, RoleplayStore.Character c, String account) {
        Msg.raw(to, "§6" + c.name() + " §7(played by " + account + ")");
        if (!c.age().isEmpty()) Msg.raw(to, "§7Age: §f" + c.age());
        if (!c.bio().isEmpty()) Msg.raw(to, "§7" + c.bio());
    }

    /** Staff: an offensive name, age or bio goes; the character stays under a neutral name. */
    private void clear(CommandSender sender, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            Msg.err(sender, "You don't have permission.");
            return;
        }
        String name = Lookup.rest(args, 2);
        if (name.isEmpty()) {
            Msg.info(sender, "Usage: /character clear <player> <character name>");
            return;
        }
        Lookup.player(plugin, db, directory, sender, args[1], who -> Tasks.db(plugin, db, () -> store.clear(who.uuid(), name, "Nameless"), r -> {
            if (r == null) Msg.err(sender, "Could not save that (database error).");
            else if (r != Status.OK) Msg.err(sender, who.name() + " has no character called " + name + ".");
            else {
                audit.record(sender.getName(), "character-clear", who.name(), name);
                Msg.ok(sender, "Cleared the name, age and bio of " + name + ".");
                if (Bukkit.getPlayer(who.uuid()) != null) load(who.uuid());
            }
        }));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (command.getName().equalsIgnoreCase("roll")) {
            if (args.length == 1) out.addAll(List.of("d6", "d20", "2d6", "d100"));
        } else if (command.getName().equalsIgnoreCase("character")) {
            if (args.length == 1) {
                out.addAll(List.of("create", "use", "set", "list", "view", "delete"));
                if (sender.hasPermission(ADMIN)) out.add("clear");
            } else if (args.length == 2) {
                switch (args[0].toLowerCase(Locale.ROOT)) {
                    case "set" -> out.addAll(List.of("name", "age", "bio"));
                    case "view", "who", "clear" -> out.addAll(Lookup.onlineNames());
                    case "use" -> out.add("none");
                    default -> { }
                }
            }
        }
        return Lookup.matching(out, args);
    }
}
