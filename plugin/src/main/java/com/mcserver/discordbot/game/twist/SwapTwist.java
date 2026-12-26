package com.mcserver.discordbot.game.twist;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Death swap: leave a trap, change places, and whoever dies in it is your point. It takes two players.
 */
final class SwapTwist extends Twist {

    static final int PLAYERS = 2;
    static final Info INFO = Info.of("swap", "Death swap", "You swap places every few minutes. Leave a trap: if they die in it, you score.", "ENDER_PEARL", SwapTwist::new)
            .how("Stand somewhere deadly right before the swap: high in the air, beside lava, in deep water.", "Whoever dies within 30 seconds in the place you came from is your point.").atLeast(PLAYERS);

    private static final int COUNT_DOWN = 5;
    private static final int BLAME_SECONDS = 30;
    /** How long a round waits for a second player who left. */
    private static final int PATIENCE = 30;

    private int clock;
    private int alone;
    /** Whose place a player was moved to, and for how long their death still counts for that one. */
    private final Map<UUID, UUID> trapper = new HashMap<>();
    private final Map<UUID, Integer> score = new HashMap<>();
    private int blame;

    @Override
    protected void start() {
        stage.tell("Places are swapped every " + Stage.minutes(stage.number("swap-minutes")) + ". Build a trap before that!");
    }

    @Override
    protected void stop() {
        if (score.isEmpty()) return;
        UUID best = Collections.max(score.entrySet(), Map.Entry.comparingByValue()).getKey();
        stage.tell("Most points: §f" + Bukkit.getOfflinePlayer(best).getName() + "§7, " + score.get(best) + ".");
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        UUID owner = trapper.remove(e.getEntity().getUniqueId());
        Player winner = owner == null || blame <= 0 ? null : Bukkit.getPlayer(owner);
        if (winner == null) return;
        int points = score.merge(owner, 1, Integer::sum);
        stage.tell("§f" + winner.getName() + "§7's trap got §f" + e.getEntity().getName() + "§7! Points: " + points);
    }

    @Override
    protected void second() {
        // Who waits to respawn still plays.
        long here = stage.everyone().stream().filter(p -> p.isDead() || stage.plays(p)).count();
        alone = here < PLAYERS ? alone + 1 : 0;
        if (alone >= PATIENCE) stage.finish("Death Swap is over: only one player is left.");
        else if (alone == 0) playing();
    }

    private void playing() {
        if (blame > 0) blame--;
        List<Player> players = stage.players();
        int left = stage.number("swap-minutes") * 60 - ++clock;
        if (left > 0) {
            if (left <= COUNT_DOWN) for (Player p : players) stage.hint(p, "§eSwapping places in " + left + "...");
            return;
        }
        if (players.size() < PLAYERS) return; // the other one is just respawning
        clock = 0;
        List<Player> order = new ArrayList<>(players);
        Collections.shuffle(order, ThreadLocalRandom.current());
        List<Location> places = order.stream().map(Player::getLocation).toList();
        for (int i = 0; i < order.size(); i++) {
            Player p = order.get(i);
            p.leaveVehicle();
            p.setFallDistance(0);
            // Not "by a plugin": that is refused during a Manhunt, where nobody may warp away.
            p.teleport(places.get((i + 1) % places.size()), PlayerTeleportEvent.TeleportCause.UNKNOWN);
            trapper.put(p.getUniqueId(), order.get((i + 1) % order.size()).getUniqueId());
        }
        blame = BLAME_SECONDS;
        stage.tell("Everyone swapped places!");
    }
}
