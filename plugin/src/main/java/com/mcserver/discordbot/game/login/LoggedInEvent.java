package com.mcserver.discordbot.game.login;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;

/** Someone who had to log in has done so. What belongs to arriving and was held back until now can happen. */
public final class LoggedInEvent extends PlayerEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    LoggedInEvent(Player player) {
        super(player);
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
