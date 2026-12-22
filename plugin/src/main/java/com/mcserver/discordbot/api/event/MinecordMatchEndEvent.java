package com.mcserver.discordbot.api.event;

import org.bukkit.event.HandlerList;

import java.util.List;
import java.util.UUID;

/** A match in an arena was decided. */
public final class MinecordMatchEndEvent extends MinecordEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String arena;
    private final String game;
    private final List<UUID> winners;

    public MinecordMatchEndEvent(String arena, String game, List<UUID> winners) {
        this.arena = arena;
        this.game = game;
        this.winners = winners;
    }

    public String getArena() {
        return arena;
    }

    public String getGame() {
        return game;
    }

    public List<UUID> getWinners() {
        return winners;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
