package com.mcserver.discordbot.api.event;

import org.bukkit.event.HandlerList;

/** A server event (tournament, hunt, goal, boss or season) started or ended. */
public final class MinecordGameEventEvent extends MinecordEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final long id;
    private final String type;
    private final String title;
    private final boolean started;

    public MinecordGameEventEvent(long id, String type, String title, boolean started) {
        this.id = id;
        this.type = type;
        this.title = title;
        this.started = started;
    }

    public long getId() {
        return id;
    }

    public String getType() {
        return type;
    }

    public String getTitle() {
        return title;
    }

    /** False when it ended. */
    public boolean isStarted() {
        return started;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
