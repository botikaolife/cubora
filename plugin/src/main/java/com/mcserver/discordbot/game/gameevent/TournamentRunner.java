package com.mcserver.discordbot.game.gameevent;

import com.mcserver.discordbot.game.arena.Arena;
import com.mcserver.discordbot.game.arena.ArenasModule;
import com.mcserver.discordbot.game.arena.GameKind;
import com.mcserver.discordbot.game.arena.Match;
import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Rounds in the arenas of one game until one player is left. Who is offline or busy when their match is called has a
 * minute to be ready. A draw is decided by lot. After the end, each entry's score is higher for a better place.
 */
final class TournamentRunner extends Runner {

    /** Seconds a called player has to be ready. */
    private static final int WAIT = 60;

    private final ArenasModule arenas;
    private final List<Arena> kept = new ArrayList<>();
    private final List<List<UUID>> waiting = new ArrayList<>();
    private final Map<List<UUID>, Integer> waited = new HashMap<>();
    private final List<UUID> advancing = new ArrayList<>();
    /** Who went out, by round; the last round is split by how the final went. Best places are at the end. */
    private final List<List<UUID>> out = new ArrayList<>();
    private final List<UUID> roundOut = new ArrayList<>();
    private final Set<Match> matches = new HashSet<>();
    private GameKind game;
    private int size;
    private int round;
    private boolean last;
    private boolean stopped;

    TournamentRunner(GameEvent event, EventsModule events, ArenasModule arenas) {
        super(event, events);
        this.arenas = arenas;
    }

    @Override
    String start() {
        game = GameKind.find(event.option("game"));
        if (!events.running("arenas")) return "the arenas module is switched off";
        kept.addAll(arenas.openFor(game));
        if (kept.isEmpty()) return "there is no open arena for " + game.label;
        List<UUID> players = new ArrayList<>();
        for (UUID u : event.entries.keySet()) if (Bukkit.getPlayer(u) != null) players.add(u);
        if (players.size() < 2) {
            kept.clear();
            return "fewer than two players who signed up are here";
        }
        // Every arena of the event takes groups of the same size, so no round depends on where it is played.
        size = kept.stream().mapToInt(a -> a.max).min().orElse(2);
        size = Math.max(2, size);
        arenas.reserve(kept);
        round(players);
        return null;
    }

    private void round(List<UUID> players) {
        round++;
        advancing.clear();
        roundOut.clear();
        Collections.shuffle(players);
        EventRules.Round r = EventRules.round(players, Math.max(2, game.min), size);
        waiting.addAll(r.groups());
        last = r.groups().size() == 1 && r.byes().isEmpty();
        advancing.addAll(r.byes());
        events.tellAll("§f" + event.title + "§7: " + (last ? "the final with " : "round " + round + " with ") + players.size() + " players.");
        for (UUID u : r.byes()) say(u, "You go to the next round without playing.");
    }

    private static void say(UUID u, String text) {
        Player p = Bukkit.getPlayer(u);
        if (p != null) Msg.info(p, text);
    }

    @Override
    void second() {
        if (stopped) return;
        if (!events.running("arenas")) {
            events.cancel(event, "the arenas module was switched off");
            return;
        }
        for (List<UUID> group : List.copyOf(waiting)) {
            // One closed by staff meanwhile is skipped; without any left the event can't go on.
            Arena free = kept.stream().filter(arenas::isFree).findFirst().orElse(null);
            if (free == null) {
                if (matches.isEmpty() && kept.stream().noneMatch(a -> a.open)) events.cancel(event, "its arenas were closed");
                return;
            }
            call(group, free);
            if (stopped) return;
        }
        if (waiting.isEmpty() && matches.isEmpty()) roundOver();
    }

    private void call(List<UUID> group, Arena arena) {
        List<Player> ready = new ArrayList<>();
        for (UUID u : group) {
            Player p = Bukkit.getPlayer(u);
            String no = p == null ? "" : arenas.refusal(p);
            if (no == null) ready.add(p);
            else if (p != null && waited.getOrDefault(group, 0) % 20 == 0) Msg.err(p, "Your match in " + event.title + " is ready. " + no);
        }
        int seconds = waited.merge(group, 1, Integer::sum);
        if (ready.size() < group.size() && seconds < WAIT) return;
        waiting.remove(group);
        waited.remove(group);
        for (UUID u : group) if (ready.stream().noneMatch(p -> p.getUniqueId().equals(u))) roundOut.add(u);
        if (ready.size() < 2) {
            for (Player p : ready) {
                advancing.add(p.getUniqueId());
                Msg.info(p, "Nobody else was ready, so you win this one.");
            }
            return;
        }
        List<UUID> playing = ready.stream().map(Player::getUniqueId).toList();
        Match[] match = new Match[1];
        match[0] = arenas.play(arena, ready, event.id, result -> played(match[0], playing, result));
        if (match[0].phase() != Match.Phase.OVER) matches.add(match[0]); // it may have been called off at once
    }

    private void played(Match match, List<UUID> group, Match.Result result) {
        matches.remove(match);
        if (stopped) return;
        List<List<UUID>> places = result.decided() ? result.standing().places() : List.of();
        List<UUID> best = places.isEmpty() ? List.of() : places.get(0);
        UUID winner;
        if (best.size() == 1) {
            winner = best.get(0);
        } else {
            // A draw, or it was stopped: the lot decides among those who were left.
            List<UUID> left = new ArrayList<>(places.size() > 1 && best.isEmpty() ? places.get(1) : group);
            left.removeIf(u -> Bukkit.getPlayer(u) == null);
            if (left.isEmpty()) left = new ArrayList<>(group);
            winner = left.get(ThreadLocalRandom.current().nextInt(left.size()));
            events.tellAll("§f" + event.title + "§7: no winner in that match, so the lot decides: " + name(winner) + ".");
        }
        advancing.add(winner);
        if (last) {
            // The final gives every place, not only the first. Who missed it is behind those who played.
            if (!roundOut.isEmpty()) out.add(List.copyOf(roundOut));
            roundOut.clear();
            List<UUID> rest = new ArrayList<>(group);
            rest.remove(winner);
            List<UUID> unplaced = new ArrayList<>(rest);
            for (List<UUID> g : places) unplaced.removeAll(g);
            if (!unplaced.isEmpty()) out.add(unplaced);
            for (int i = places.size() - 1; i >= 0; i--) {
                List<UUID> g = new ArrayList<>(places.get(i));
                g.remove(winner);
                if (!g.isEmpty()) out.add(g);
            }
        } else {
            for (UUID u : group) if (!u.equals(winner)) roundOut.add(u);
            events.tellAll("§f" + event.title + "§7: " + name(winner) + " goes to the next round.");
        }
    }

    private String name(UUID u) {
        GameEvent.Entry e = event.entries.get(u);
        return e == null ? "?" : e.name;
    }

    private void roundOver() {
        if (!roundOut.isEmpty()) out.add(List.copyOf(roundOut));
        roundOut.clear();
        if (advancing.size() > 1) {
            round(new ArrayList<>(advancing));
            return;
        }
        if (advancing.isEmpty()) {
            events.cancel(event, "nobody was left to play");
            return;
        }
        out.add(List.copyOf(advancing));
        for (int i = 0; i < out.size(); i++) for (UUID u : out.get(i)) event.score(u, name(u), i + 1);
        events.finish(event, true, "");
    }

    @Override
    void stop() {
        stopped = true;
        for (Match m : List.copyOf(matches)) if (m.phase() != Match.Phase.OVER) events.callOff(m);
        matches.clear();
        arenas.release(kept);
    }
}
