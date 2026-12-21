package com.mcserver.discordbot.game.mod;

import java.util.Objects;
import java.util.UUID;

/**
 * One stored punishment. Immutable: revoking returns a new value. A punishment is never deleted, only revoked, so the
 * history stays complete (same rule as Discord warnings).
 *
 * @param id         database id, 0 before it is stored
 * @param actor      who issued it, null for the console
 * @param actorName  name shown in history ("console" for the console)
 * @param createdAt  epoch seconds
 * @param expiresAt  epoch seconds when a mute ends, null for permanent (and for every warning)
 * @param revokedAt  epoch seconds when it was lifted, null while not lifted
 * @param revokedBy  name of whoever lifted it, null while not lifted
 */
public record Punishment(long id, UUID target, String targetName, UUID actor, String actorName, PunishKind kind,
                         String reason, long createdAt, Long expiresAt, Long revokedAt, String revokedBy) {

    public Punishment {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(kind, "kind");
        if (targetName == null || targetName.isBlank()) throw new IllegalArgumentException("target name is missing");
        if (actorName == null || actorName.isBlank()) throw new IllegalArgumentException("actor name is missing");
        if (reason == null || reason.isBlank()) throw new IllegalArgumentException("reason is missing");
        if (kind == PunishKind.WARN && expiresAt != null) throw new IllegalArgumentException("a warning cannot expire");
        if (expiresAt != null && expiresAt <= createdAt) throw new IllegalArgumentException("a mute must end after it starts");
        if ((revokedAt == null) != (revokedBy == null)) throw new IllegalArgumentException("revokedAt and revokedBy go together");
    }

    public boolean permanent() {
        return expiresAt == null;
    }

    public boolean revoked() {
        return revokedAt != null;
    }

    /** True while it counts: not revoked and, for a mute, not yet ended. A warning counts until it is revoked. */
    public boolean active(long nowSeconds) {
        if (revoked()) return false;
        return expiresAt == null || expiresAt > nowSeconds;
    }

    /** The same punishment, lifted now by {@code by}. Revoking twice keeps the first revoke. */
    public Punishment revoke(long nowSeconds, String by) {
        if (revoked()) return this;
        return new Punishment(id, target, targetName, actor, actorName, kind, reason, createdAt, expiresAt, nowSeconds, by);
    }
}
