package com.mcserver.discordbot.game.mod;

import com.mcserver.discordbot.game.util.Durations;

import java.util.UUID;

/**
 * A ban or a kick, as stored in {@code mc_sanctions}. A ban with no {@code expiresAt} is permanent. Rows are never
 * deleted: lifting a ban sets {@code revokedAt}/{@code revokedBy}.
 */
public record Sanction(long id, UUID target, String targetName, String actorName, String kind, String reason,
                       long createdAt, Long expiresAt, Long revokedAt, String revokedBy) {

    public static final String BAN = "BAN";
    public static final String KICK = "KICK";

    /** True for a ban that is not lifted and not yet over at {@code now}. Kicks are never active. */
    public boolean activeAt(long now) {
        return BAN.equals(kind) && revokedAt == null && (expiresAt == null || expiresAt > now);
    }

    /** The text a banned player sees when they try to join. */
    public String joinMessage(long now) {
        String length = expiresAt == null ? "permanently" : "for another " + Durations.format(expiresAt - now);
        return "You are banned " + length + ".\nReason: " + reason + "\nCase B" + id + " - you can appeal on Discord or with staff.";
    }

    /** One line for staff history views. */
    public String line(long now) {
        String state;
        if (KICK.equals(kind)) state = "kick";
        else if (revokedAt != null) state = "ban (lifted by " + revokedBy + ")";
        else if (expiresAt == null) state = "permanent ban";
        else if (expiresAt > now) state = "ban, " + Durations.format(expiresAt - now) + " left";
        else state = "ban (over)";
        return "B" + id + " " + state + " by " + actorName + ", " + Durations.format(now - createdAt) + " ago: " + reason;
    }
}
