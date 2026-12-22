package com.mcserver.discordbot.game.hook;

import com.mcserver.discordbot.settings.ModuleLifecycle;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.plugin.Plugin;

import java.util.List;

/**
 * A module that works with another plugin. It may be on without that plugin: then it waits, and connects when the
 * plugin starts. A plugin that turns out to be incompatible is reported and left alone; Minecord goes on without it.
 */
abstract class Hook implements ModuleLifecycle, Listener {

    protected final Plugin plugin;
    final String id;
    final String title;
    /** Any one of these is enough. */
    final List<String> wanted;
    private Plugin other;
    private String problem;

    Hook(Plugin plugin, String id, String title, String... wanted) {
        this.plugin = plugin;
        this.id = id;
        this.title = title;
        this.wanted = List.of(wanted);
    }

    /** Connects to {@code other}. Must undo what it did when it throws; {@link #detach} is not called then. */
    protected abstract void attach(Plugin other) throws Exception;

    protected abstract void detach();

    @Override
    public final void enable() {
        problem = null;
        Bukkit.getPluginManager().registerEvents(this, plugin);
        for (String name : wanted) {
            Plugin p = Bukkit.getPluginManager().getPlugin(name);
            if (p != null && p.isEnabled()) connect(p);
        }
    }

    @Override
    public final void disable() {
        HandlerList.unregisterAll((Listener) this);
        disconnect();
    }

    private void connect(Plugin p) {
        if (other != null) return;
        try {
            attach(p);
            other = p;
            problem = null;
            plugin.getLogger().info("Connected to " + label(p) + ".");
        } catch (Exception | LinkageError e) {
            Throwable cause = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e;
            problem = label(p) + " does not fit this Minecord version (" + cause + ")";
            plugin.getLogger().warning(problem + ". Everything else keeps working.");
        }
    }

    private void disconnect() {
        if (other == null) return;
        other = null;
        try {
            detach();
        } catch (RuntimeException | LinkageError e) {
            plugin.getLogger().warning(title + " could not be disconnected cleanly: " + e);
        }
    }

    static String label(Plugin p) {
        return p.getName() + " " + p.getDescription().getVersion();
    }

    @EventHandler
    public final void onPluginEnable(PluginEnableEvent e) {
        if (wanted.contains(e.getPlugin().getName())) connect(e.getPlugin());
    }

    @EventHandler
    public final void onPluginDisable(PluginDisableEvent e) {
        if (e.getPlugin() == other) disconnect();
    }

    final boolean connected() {
        return other != null;
    }

    /** The wanted plugin that is on this server, or null. */
    final Plugin present() {
        for (String name : wanted) {
            Plugin p = Bukkit.getPluginManager().getPlugin(name);
            if (p != null) return p;
        }
        return null;
    }

    /** What went wrong, or null. */
    final String problem() {
        return problem;
    }
}
