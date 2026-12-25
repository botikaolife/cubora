package com.mcserver.discordbot.game.worlds;

import com.mcserver.discordbot.game.util.Msg;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.server.ServerCommandEvent;
import org.bukkit.event.server.ServerListPingEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Nobody is let in while worlds or the lobby are being made: the server stands still for many seconds then, and the
 * game of whoever is on their way in freezes or is thrown out. The launcher only types what it wants after the server
 * says "Done", so the door also stays shut for a moment after each start. Always on.
 */
public final class FrontDoor implements Listener {

    /** The launcher waits for this line. Never change it. */
    static final String READY = "Cubora is ready: players can join.";
    private static final Set<String> SETUP = Set.of("worlds", "settings", "profiles", "hub", "setup");
    private static final Set<String> QUESTIONS = Set.of("json", "list", "status", "info");
    private static final int EVERY = 10;

    /** When the door may open. Pure. */
    static final class Wait {
        static final long FIRST_START = 12_000, START = 4_000, AFTER_WORK = 4_000, LONGEST = 15 * 60_000L;
        private long until;
        private long since = -1;

        void start(long now, boolean first) {
            until = now + (first ? FIRST_START : START);
        }

        /** Something is being made, or more is on its way. */
        void work(long now) {
            if (since < 0) since = now;
            until = Math.max(until, now + AFTER_WORK);
        }

        /** Work that never ends must not lock everybody out for good. */
        boolean over(long now) {
            if (now < until && (since < 0 || now - since < LONGEST)) return false;
            since = -1;
            return true;
        }
    }

    private final Plugin plugin;
    private final BooleanSupplier working;
    private final NamespacedKey opened;
    private final Wait wait = new Wait();
    /** Read by the threads that answer players at the door. */
    private volatile boolean shut = true;
    private volatile boolean building;
    private boolean started;

    /** @param working worlds or the lobby are being made right now */
    public FrontDoor(Plugin plugin, BooleanSupplier working) {
        this.plugin = plugin;
        this.working = working;
        this.opened = new NamespacedKey(plugin, "door_opened");
    }

    /** The scheduler begins to run once the server is up. */
    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::look, 1, EVERY);
    }

    /** Called right before something that makes the server stand still. Main thread. */
    public void busy() {
        building = true;
        shut = true;
        wait.work(System.currentTimeMillis());
    }

    private void look() {
        long now = System.currentTimeMillis();
        World main = Bukkit.getWorlds().get(0);
        if (!started) {
            started = true;
            building |= !main.getPersistentDataContainer().has(opened, PersistentDataType.BYTE);
            wait.start(now, building);
        }
        if (working.getAsBoolean()) busy();
        if (!shut || !wait.over(now)) return;
        shut = false;
        building = false;
        main.getPersistentDataContainer().set(opened, PersistentDataType.BYTE, (byte) 1);
        Bukkit.getConsoleSender().sendMessage(READY);
    }

    /** More is on its way as long as the server is being set up from the console. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onConsole(ServerCommandEvent e) {
        if (shut && setsUp(e.getCommand())) wait.work(System.currentTimeMillis());
    }

    static boolean setsUp(String line) {
        String[] words = line.strip().toLowerCase(Locale.ROOT).split("\\s+");
        return SETUP.contains(words[0]) && (words.length < 2 || !QUESTIONS.contains(words[1]) && !(words.length > 2 && QUESTIONS.contains(words[2])));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onLogin(AsyncPlayerPreLoginEvent e) {
        if (!shut || Bukkit.isPrimaryThread()) return;
        e.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, Component.text(Msg.tr(null, building
                ? "Still building the worlds, try again in about a minute." : "The server is still starting. Try again in a moment.")));
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onList(ServerListPingEvent e) {
        if (shut && building) e.motd(Component.text(Msg.tr(null, "Still building the worlds. Ready in about a minute.")));
    }
}
