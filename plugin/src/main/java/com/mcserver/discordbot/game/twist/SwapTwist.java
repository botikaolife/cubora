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
 * Death swap: leave a trap, change places, and whoever dies in it is your point. Nothing happens until somebody starts
 * a round, and it takes two players.
 */
final class SwapTwist extends Twist implements Twist.Round {

    static final Info INFO = Info.of("swap", "Death swap", "You swap places every few minutes. Leave a trap: if they die in it, you score. /twist start begins.", "ENDER_PEARL", SwapTwist::new);

    static final int PLAYERS = 2;
    private static final int COUNT_DOWN = 5;
    private static final int BLAME_SECONDS = 30;
    /** Seconds between two lines in the chat that say how to start. */
    private static final int REMIND = 120;

    private enum State { WAITING, COUNTING, PLAYING }

    private State state = State.WAITING;
    private int clock;
    private int remind;
    /** Whose place a player was moved to, and for how long their death still counts for that one. */
    private final Map<UUID, UUID> trapper = new HashMap<>();
    private final Map<UUID, Integer> score = new HashMap<>();
    private int blame;

    @Override
    public String begin(String by) {
        if (state != State.WAITING) return "Death Swap is running already. /twist stop ends it.";
        if (stage.players().size() < PLAYERS) return "Death Swap needs at least two players in this world.";
        state = State.COUNTING;
        clock = stage.number("swap-countdown");
        score.clear();
        stage.tell(by + " started Death Swap. Get ready!");
        return null;
    }

    @Override
    public String end(String by) {
        if (state == State.WAITING) return "Death Swap is not running.";
        stage.tell(by + " stopped Death Swap.");
        over();
        return null;
    }

    private void over() {
        if (!score.isEmpty()) {
            UUID best = Collections.max(score.entrySet(), Map.Entry.comparingByValue()).getKey();
            stage.tell("Most points: §f" + Bukkit.getOfflinePlayer(best).getName() + "§7, " + score.get(best) + ".");
        }
        state = State.WAITING;
        remind = 0;
        trapper.clear();
        blame = 0;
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
        int here = (int) stage.everyone().stream().filter(p -> p.isDead() || stage.plays(p)).count();
        switch (state) {
            case WAITING -> waiting(here);
            case COUNTING -> {
                if (here < PLAYERS) {
                    stage.tell("Death Swap was called off: it needs at least two players.");
                    over();
                } else if (clock > 0) {
                    for (Player p : stage.players()) stage.title(p, "§e" + clock, "§7Death Swap begins");
                    clock--;
                } else {
                    state = State.PLAYING;
                    for (Player p : stage.players()) stage.title(p, "§aGo!", "§7Build a trap before you swap");
                    stage.tell("Places are swapped every " + Stage.minutes(stage.number("swap-minutes")) + ". /twist stop ends the round.");
                }
            }
            case PLAYING -> {
                if (here < PLAYERS) {
                    stage.tell("Death Swap is over: only one player is left.");
                    over();
                } else playing();
            }
        }
    }

    private void waiting(int here) {
        for (Player p : stage.players()) stage.hint(p, here < PLAYERS ? "§7Death Swap needs one more player" : "§eDeath Swap: type /twist start");
        if (here >= PLAYERS && remind-- <= 0) {
            remind = REMIND;
            for (Player p : stage.players()) stage.button(p, "Death Swap is ready when you are.", "[Start]", "/twist start");
        }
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
