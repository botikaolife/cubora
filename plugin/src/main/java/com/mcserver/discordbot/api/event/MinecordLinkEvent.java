package com.mcserver.discordbot.api.event;

import org.bukkit.event.HandlerList;

import java.util.UUID;

/** A player linked a Discord account, or the link was removed. */
public final class MinecordLinkEvent extends MinecordEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID player;
    private final String discordId;
    private final boolean linked;

    public MinecordLinkEvent(UUID player, String discordId, boolean linked) {
        this.player = player;
        this.discordId = discordId;
        this.linked = linked;
    }

    /** Null when a link was removed and it is not known whose it was. */
    public UUID getPlayer() {
        return player;
    }

    public String getDiscordId() {
        return discordId;
    }

    public boolean isLinked() {
        return linked;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
