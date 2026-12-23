package com.mcserver.discordbot.game.custom;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Adds and removes server commands while the server runs. Never takes a name that is in use. Main thread. */
final class CommandRegistrar {

    private final Plugin plugin;
    private final String prefix;
    private final List<Command> ours = new ArrayList<>();
    private boolean refresh;

    CommandRegistrar(Plugin plugin) {
        this.plugin = plugin;
        this.prefix = plugin.getName().toLowerCase(java.util.Locale.ROOT);
    }

    /** Whether something else has this name. */
    boolean taken(String label) {
        Command c = Bukkit.getCommandMap().getCommand(label);
        return c != null && !ours.contains(c);
    }

    void replace(List<? extends Command> commands) {
        CommandMap map = Bukkit.getCommandMap();
        Map<String, Command> known = map.getKnownCommands();
        for (Command c : ours) {
            for (String label : labels(c)) {
                if (known.get(label) == c) known.remove(label);
            }
            c.unregister(map);
        }
        boolean had = !ours.isEmpty();
        ours.clear();
        for (Command c : commands) {
            map.register(prefix, c);
            ours.add(c);
        }
        if (had || !ours.isEmpty()) tellClients();
    }

    private List<String> labels(Command c) {
        List<String> out = new ArrayList<>();
        List<String> names = new ArrayList<>(c.getAliases());
        names.add(c.getName());
        for (String n : names) {
            out.add(n);
            out.add(prefix + ":" + n);
        }
        return out;
    }

    /** Rebuilds what clients suggest. Once per tick, because an owner may change several things at a time. */
    private void tellClients() {
        if (refresh || !plugin.isEnabled()) return;
        refresh = true;
        Bukkit.getScheduler().runTask(plugin, () -> {
            refresh = false;
            try {
                // Not in the API. Without it a new command works, but is shown in red while it is typed.
                Bukkit.getServer().getClass().getMethod("syncCommands").invoke(Bukkit.getServer());
            } catch (ReflectiveOperationException | RuntimeException e) {
                plugin.getLogger().fine("Command suggestions could not be rebuilt: " + e);
            }
            for (Player p : Bukkit.getOnlinePlayers()) p.updateCommands();
        });
    }
}
