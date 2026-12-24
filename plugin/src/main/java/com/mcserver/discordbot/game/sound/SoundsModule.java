package com.mcserver.discordbot.game.sound;

import com.mcserver.discordbot.compat.ServerCompat;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import io.netty.channel.Channel;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The {@code sounds} module: hands players the resource pack with sounds the owner and friends recorded in the launcher,
 * {@code plugins/Minecord/sounds/pack.zip}. It travels through the Minecraft port (see {@link PackDoor}), so it works
 * wherever a player can join. Main thread only, except for what {@link PackDoor} reads.
 */
public final class SoundsModule implements Listener, CommandExecutor, TabCompleter {

    public static final String MANAGE = "minecord.sounds";

    /** Always the same, so that a changed pack takes the place of the one before. */
    private static final UUID ID = UUID.fromString("c0b0fa5e-50d5-4c0b-8a5e-5011d5c0b0fa");
    private static final Key DOOR = Key.key("cubora", "sounds");
    private static final String PROMPT = "This server has its own sounds. Do you want to hear them?";

    private final Plugin plugin;
    private final SettingsService settings;
    private final Path file;
    private volatile SoundPack pack;
    private boolean on;
    private boolean told;

    public SoundsModule(Plugin plugin, SettingsService settings) {
        this.plugin = plugin;
        this.settings = settings;
        this.file = plugin.getDataFolder().toPath().resolve("sounds").resolve("pack.zip");
    }

    public void start() {
        try {
            openDoor();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("This server does not let Cubora answer on the Minecraft port", e);
        }
        on = true;
        load(problem -> {
            if (problem != null) plugin.getLogger().warning("The sound pack could not be read: " + problem);
        });
    }

    public void stop() {
        on = false;
        closeDoor();
        if (pack != null) for (Player p : Bukkit.getOnlinePlayers()) ServerCompat.removePack(p, ID);
        pack = null;
    }

    /** Reads the file again and gives it to everyone who is online. {@code then} hears what went wrong, or null. */
    private void load(Consumer<String> then) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            SoundPack fresh = null;
            String problem = null;
            try {
                fresh = SoundPack.read(file);
            } catch (IOException e) {
                problem = e.getMessage();
            }
            SoundPack found = fresh;
            String wrong = problem;
            if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin, () -> {
                if (!on) return;
                if (wrong == null) use(found);
                then.accept(wrong);
            });
        });
    }

    private void use(SoundPack fresh) {
        SoundPack before = pack;
        pack = fresh;
        told = false;
        if (fresh == null) {
            if (before != null) for (Player p : Bukkit.getOnlinePlayers()) ServerCompat.removePack(p, ID);
            return;
        }
        // The game stands still for a moment while it loads a pack, so nobody gets the same one twice.
        if (before != null && fresh.path().equals(before.path())) return;
        for (Player p : Bukkit.getOnlinePlayers()) give(p);
    }

    private void give(Player p) {
        SoundPack now = pack;
        if (now == null) return;
        String elsewhere = settings.get("sounds.address").trim();
        String url = elsewhere.isEmpty() ? now.url(p.getVirtualHost()) : elsewhere;
        if (url == null) return;
        if (!ServerCompat.addPack(p, ID, url, now.sha1(), Msg.tr(p, PROMPT), settings.getBoolean("sounds.required")) && !told) {
            told = true;
            plugin.getLogger().warning("Before Minecraft 1.20.3 a player can only have one resource pack. This server already has one in server.properties, so its own sounds are not sent.");
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        give(event.getPlayer());
    }

    @EventHandler
    public void onStatus(PlayerResourcePackStatusEvent event) {
        if (told || pack == null || event.getStatus() != PlayerResourcePackStatusEvent.Status.FAILED_DOWNLOAD || !ServerCompat.isPack(event, ID)) return;
        told = true;
        plugin.getLogger().warning("The game of " + event.getPlayer().getName() + " could not download the server's sounds. Behind a proxy such as Velocity, "
                + "put the pack on the web and set its address: /settings set sounds.address");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(MANAGE)) {
            Msg.err(sender, "You don't have permission.");
            return true;
        }
        if (args.length == 0) {
            SoundPack now = pack;
            if (now == null) Msg.info(sender, "There are no recorded sounds yet. Record them in the Cubora launcher, on its Sounds page.");
            else Msg.info(sender, "Players get your sounds when they join (" + now.kilobytes() + " KB). /sounds reload sends a changed pack.");
        } else if (args[0].equalsIgnoreCase("reload")) {
            // The launcher reads these two lines, so they stay as they are in every language.
            load(problem -> sender.sendMessage(problem == null ? "Cubora sounds done: " + (pack == null ? "none" : pack.kilobytes() + " KB") : "Cubora sounds failed: " + problem));
        } else {
            Msg.info(sender, "Usage: /sounds [reload]");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        return args.length == 1 && sender.hasPermission(MANAGE) && "reload".startsWith(args[0].toLowerCase(java.util.Locale.ROOT)) ? List.of("reload") : List.of();
    }

    // ---- Paper has this in the server, but not in its API

    private void openDoor() throws ReflectiveOperationException {
        Class<?> listener = Class.forName("io.papermc.paper.network.ChannelInitializeListener");
        Object door = Proxy.newProxyInstance(listener.getClassLoader(), new Class<?>[] {listener}, (self, method, arguments) -> switch (method.getName()) {
            case "afterInitChannel" -> {
                ((Channel) arguments[0]).pipeline().addFirst("cubora-sounds", new PackDoor(() -> pack));
                yield null;
            }
            case "equals" -> self == arguments[0];
            case "hashCode" -> System.identityHashCode(self);
            default -> "Cubora sounds";
        });
        holder().getMethod("addListener", Key.class, listener).invoke(null, DOOR, door);
    }

    private void closeDoor() {
        try {
            holder().getMethod("removeListener", Key.class).invoke(null, DOOR);
        } catch (ReflectiveOperationException e) {
            plugin.getLogger().warning("The door for sounds stays open until the next restart: " + e.getMessage());
        }
    }

    private static Class<?> holder() throws ClassNotFoundException {
        return Class.forName("io.papermc.paper.network.ChannelInitializeListenerHolder");
    }
}
