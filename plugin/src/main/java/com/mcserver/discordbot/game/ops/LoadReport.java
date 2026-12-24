package com.mcserver.discordbot.game.ops;

import net.dv8tion.jda.api.utils.data.DataObject;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * {@code /cubora load}: what every world holds right now, for the launcher's home page. The counts are exact.
 * Minecraft does not say how much time each world or player takes, so whoever shows this calls any share an estimate.
 * The lines are read by the launcher (load.js).
 */
public final class LoadReport {

    static final String HEAD = "Cubora load: ";
    static final String WORLD = "Cubora load world: ";
    /** How far from a player a creature or item counts as theirs. */
    private static final int NEAR = 128;

    private LoadReport() {
    }

    /** The Nether and the End belong to their world. */
    static String base(String world) {
        return world.replaceFirst("_(nether|the_end)$", "");
    }

    private static final class Sum {
        int players;
        int chunks;
        int things;
        String busiest;
        int near = -1;
    }

    /** Must run on the main thread. */
    public static void send(CommandSender to, UnaryOperator<String> nameOf) {
        Map<String, Sum> worlds = new LinkedHashMap<>();
        for (World world : Bukkit.getWorlds()) {
            Sum sum = worlds.computeIfAbsent(base(world.getName()), k -> new Sum());
            List<Player> players = world.getPlayers();
            List<Entity> things = new ArrayList<>(world.getEntities());
            things.removeIf(e -> e instanceof Player);
            sum.players += players.size();
            sum.chunks += world.getLoadedChunks().length;
            sum.things += things.size();
            for (Player player : players) {
                var at = player.getLocation();
                int near = 0;
                for (Entity thing : things) {
                    var there = thing.getLocation();
                    double x = there.getX() - at.getX();
                    double z = there.getZ() - at.getZ();
                    if (x * x + z * z <= NEAR * NEAR) near++;
                }
                if (near > sum.near) {
                    sum.near = near;
                    sum.busiest = player.getName();
                }
            }
        }
        DataObject head = DataObject.empty();
        head.put("version", 1);
        head.put("count", worlds.size());
        to.sendMessage(HEAD + head);
        worlds.forEach((id, sum) -> {
            DataObject o = DataObject.empty();
            o.put("name", nameOf.apply(id));
            o.put("players", sum.players);
            o.put("chunks", sum.chunks);
            o.put("things", sum.things);
            if (sum.busiest != null) {
                o.put("busiest", sum.busiest);
                o.put("near", sum.near);
            }
            to.sendMessage(WORLD + o);
        });
    }
}
