package com.mcserver.discordbot.api.event;

import org.bukkit.event.HandlerList;

/** A module was switched on or off, or failed to start. */
public final class MinecordModuleEvent extends MinecordEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String module;
    private final boolean running;

    public MinecordModuleEvent(String module, boolean running) {
        this.module = module;
        this.running = running;
    }

    /** The name used by {@code /settings}. */
    public String getModule() {
        return module;
    }

    public boolean isRunning() {
        return running;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
