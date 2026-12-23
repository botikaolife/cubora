package com.mcserver.discordbot.game.util;

import com.mcserver.discordbot.db.Database;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Finds the player a command names, online or not, and small helpers for tab completion. Main thread. */
public final class Lookup {

    private Lookup() { }

    /** Hands the player to {@code then} on the main thread, or tells the sender the name is unknown. */
    public static void player(Plugin plugin, Database db, PlayerDirectory directory, CommandSender sender, String name,
                              Consumer<PlayerDirectory.Known> then) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            then.accept(new PlayerDirectory.Known(online.getUniqueId(), online.getName()));
            return;
        }
        Tasks.db(plugin, db, () -> directory.find(name), known -> {
            if (known == null) Msg.err(sender, "No player called " + name + " has been here.");
            else then.accept(known);
        });
    }

    public static List<String> onlineNames() {
        List<String> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        return out;
    }

    /** Online names without players {@code viewer} cannot see (vanished staff). */
    public static List<String> visibleTo(Player viewer) {
        List<String> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) if (viewer.canSee(p)) out.add(p.getName());
        return out;
    }

    /** The options that start with what was typed last (any case). */
    public static List<String> matching(Iterable<String> options, String[] args) {
        String typed = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String o : options) if (o.toLowerCase(Locale.ROOT).startsWith(typed)) out.add(o);
        return out;
    }

    /** The words from {@code from} on, joined by spaces. */
    public static String rest(String[] args, int from) {
        return args.length <= from ? "" : String.join(" ", java.util.Arrays.copyOfRange(args, from, args.length)).strip();
    }
}
