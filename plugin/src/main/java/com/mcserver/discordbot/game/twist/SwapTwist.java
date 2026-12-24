package com.mcserver.discordbot.game.twist;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Everyone changes places from time to time. */
final class SwapTwist extends Twist {

    static final Info INFO = Info.of("swap", "Swapped places", "Every few minutes all players swap places. Leave the others a trap!", "ENDER_PEARL", SwapTwist::new);

    private static final int COUNT_DOWN = 5;

    private int clock;

    @Override
    protected void start() {
        stage.tell("Places are swapped every " + Stage.minutes(stage.number("swap-minutes")) + ".");
    }

    @Override
    protected void second() {
        List<Player> players = stage.players();
        if (players.size() < 2) return;
        int left = stage.number("swap-minutes") * 60 - ++clock;
        if (left > 0) {
            if (left <= COUNT_DOWN) for (Player p : players) stage.hint(p, "§eSwapping places in " + left + "...");
            return;
        }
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
        }
        stage.tell("Everyone swapped places!");
    }
}
