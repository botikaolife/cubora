package com.mcserver.discordbot.api.event;

import org.bukkit.event.HandlerList;

import java.util.UUID;

/** Staff punished a player in Minecraft, or from Discord on the Minecraft server. It already happened. */
public final class MinecordPunishmentEvent extends MinecordEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID player;
    private final String playerName;
    private final String kind;
    private final String staffName;
    private final String reason;
    private final Long expiresAt;

    public MinecordPunishmentEvent(UUID player, String playerName, String kind, String staffName, String reason, Long expiresAt) {
        this.player = player;
        this.playerName = playerName;
        this.kind = kind;
        this.staffName = staffName;
        this.reason = reason;
        this.expiresAt = expiresAt;
    }

    public UUID getPlayer() {
        return player;
    }

    public String getPlayerName() {
        return playerName;
    }

    /** BAN, KICK, MUTE or WARN. */
    public String getKind() {
        return kind;
    }

    public String getStaffName() {
        return staffName;
    }

    public String getReason() {
        return reason;
    }

    /** Epoch seconds, or null when it does not end. */
    public Long getExpiresAt() {
        return expiresAt;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
