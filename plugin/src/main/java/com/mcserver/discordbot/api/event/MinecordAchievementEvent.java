package com.mcserver.discordbot.api.event;

import org.bukkit.event.HandlerList;

import java.util.UUID;

/** A player unlocked one of Minecord's achievements. */
public final class MinecordAchievementEvent extends MinecordEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID player;
    private final String achievement;
    private final String title;

    public MinecordAchievementEvent(UUID player, String achievement, String title) {
        this.player = player;
        this.achievement = achievement;
        this.title = title;
    }

    public UUID getPlayer() {
        return player;
    }

    public String getAchievement() {
        return achievement;
    }

    public String getTitle() {
        return title;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
