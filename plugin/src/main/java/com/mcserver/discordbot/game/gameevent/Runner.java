package com.mcserver.discordbot.game.gameevent;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

/** What makes one running event tick. A runner owns what it puts in the world and removes it in {@link #stop}. Main thread only. */
abstract class Runner {

    final GameEvent event;
    final EventsModule events;

    Runner(GameEvent event, EventsModule events) {
        this.event = event;
        this.events = events;
    }

    /** Begins, or goes on after a restart. Returns why it can't, or null. */
    abstract String start();

    /** Four times a second. */
    void quick() { }

    void second() { }

    /** Cleans up. Runs once, whether the event was decided or called off. */
    void stop() { }

    /** Time is up. */
    void timeUp() {
        events.finish(event, true, "");
    }

    /** A player broke a block nobody placed ("mine"), killed a monster ("kill") or caught something ("fish"). */
    void did(Player player, String task, String what) { }

    void damaged(EntityDamageByEntityEvent e) { }

    void died(Entity entity) { }

    /** True for something this event put in the world. */
    boolean owns(Entity entity) {
        return false;
    }

    /** Players who count: here, alive, and not watching or in creative. */
    static boolean counts(Player p) {
        return !p.isDead() && p.getGameMode() != org.bukkit.GameMode.CREATIVE && p.getGameMode() != org.bukkit.GameMode.SPECTATOR;
    }

    static String at(Location l) {
        return l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ() + " in " + l.getWorld().getName();
    }
}
