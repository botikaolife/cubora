package com.mcserver.discordbot.linking;

import com.mcserver.discordbot.db.Database;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * Storage for Discord <-> Minecraft account links, in the {@code players}
 * (last known username per UUID) and {@code links} (one Discord account per
 * player, one player per Discord account) tables.
 *
 * Pending link codes live in memory only (they expire after 5 minutes anyway).
 */
public class LinkStore {

    private static final long CODE_TTL_SECONDS = 300;
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final long ATTEMPT_WINDOW_SECONDS = 600;

    private final Database db;
    private final SecureRandom random = new SecureRandom();

    private record PendingCode(UUID uuid, Instant expires) { }

    private record PendingDiscordCode(String discordId, Instant expires) { }

    private final Map<String, PendingCode> pendingCodes = new HashMap<>();
    private final Map<String, PendingDiscordCode> pendingDiscordCodes = new HashMap<>();
    private final Map<String, Deque<Instant>> failedAttempts = new HashMap<>();

    /** Discord accounts that lost their link because someone else took over the player (or the Discord account moved). */
    private final java.util.Set<String> displaced = new java.util.HashSet<>();

    /** Discord id -> Minecraft name; an empty string means "known to be unlinked". Cleared on link, unlink and name changes. */
    private static final int NAME_CACHE_MAX = 5000;
    private final Map<String, String> nameCache = new ConcurrentHashMap<>();

    public LinkStore(Database db) {
        this.db = db;
    }

    /** Remembers the player's current username. Safe to call from any thread, but does disk I/O. */
    public void recordPlayer(UUID uuid, String name) {
        db.update("INSERT INTO players(uuid, name, updated_at) VALUES (?, ?, ?)"
                        + " ON CONFLICT(uuid) DO UPDATE SET name = excluded.name, updated_at = excluded.updated_at",
                uuid.toString(), name, Instant.now().getEpochSecond());
        nameCache.clear();
    }

    /** Same as {@link #recordPlayer} but off the calling thread - use this from Bukkit's main thread. */
    public void recordPlayerAsync(UUID uuid, String name) {
        db.async(() -> recordPlayer(uuid, name));
    }

    /**
     * Records the player's name off the calling thread. If the name changed and the player is
     * linked, {@code onRenamed} receives (discordId, newName) on the database thread.
     */
    public void recordPlayerAsync(UUID uuid, String name, BiConsumer<String, String> onRenamed) {
        db.async(() -> {
            String previous = getUsername(uuid);
            recordPlayer(uuid, name);
            if (previous != null && !previous.equals(name)) {
                String discordId = getDiscordId(uuid);
                if (discordId != null) onRenamed.accept(discordId, name);
            }
        });
    }

    /** Creates a fresh 6-digit code for a Discord user to redeem in-game, replacing any earlier one. */
    public synchronized String createDiscordCode(String discordId) {
        purgeExpired();
        pendingDiscordCodes.values().removeIf(p -> p.discordId().equals(discordId));
        String code;
        do {
            code = String.format("%06d", random.nextInt(1_000_000));
        } while (pendingDiscordCodes.containsKey(code));
        pendingDiscordCodes.put(code, new PendingDiscordCode(discordId, Instant.now().plusSeconds(CODE_TTL_SECONDS)));
        return code;
    }

    /**
     * Redeems a Discord-issued code for an in-game player. Returns the Discord ID that is now
     * linked, or null if the code is unknown/expired. Failed attempts count per player UUID.
     */
    public synchronized String redeemDiscordCode(String code, UUID uuid, String name) {
        purgeExpired();
        String key = uuid.toString();
        PendingDiscordCode pending = pendingDiscordCodes.remove(code);
        if (pending == null) {
            failedAttempts.computeIfAbsent(key, k -> new ArrayDeque<>()).addLast(Instant.now());
            return null;
        }
        failedAttempts.remove(key);
        recordPlayer(uuid, name);
        link(uuid, pending.discordId());
        return pending.discordId();
    }

    /** Creates a fresh 6-digit code for the player, replacing any earlier one. */
    public synchronized String createLinkCode(UUID uuid) {
        purgeExpired();
        pendingCodes.values().removeIf(p -> p.uuid().equals(uuid));
        String code;
        do {
            code = String.format("%06d", random.nextInt(1_000_000));
        } while (pendingCodes.containsKey(code));
        pendingCodes.put(code, new PendingCode(uuid, Instant.now().plusSeconds(CODE_TTL_SECONDS)));
        return code;
    }

    public synchronized boolean isRateLimited(String discordId) {
        Deque<Instant> attempts = failedAttempts.get(discordId);
        if (attempts == null) return false;
        Instant cutoff = Instant.now().minusSeconds(ATTEMPT_WINDOW_SECONDS);
        while (!attempts.isEmpty() && attempts.peekFirst().isBefore(cutoff)) attempts.pollFirst();
        return attempts.size() >= MAX_FAILED_ATTEMPTS;
    }

    /**
     * Redeems a code for the given Discord user. Returns the linked player's UUID,
     * or null if the code is unknown/expired. Failed attempts are counted per Discord user.
     */
    public synchronized UUID redeemCode(String code, String discordId) {
        purgeExpired();
        PendingCode pending = pendingCodes.remove(code);
        if (pending == null) {
            failedAttempts.computeIfAbsent(discordId, k -> new ArrayDeque<>()).addLast(Instant.now());
            return null;
        }
        failedAttempts.remove(discordId);
        link(pending.uuid(), discordId);
        return pending.uuid();
    }

    private void link(UUID uuid, String discordId) {
        // One-to-one: drop any other link involving this player or this Discord account.
        List<String> previous = db.query("SELECT discord_id FROM links WHERE uuid = ? OR discord_id = ?",
                row -> row.getString(1), uuid.toString(), discordId);
        for (String old : previous) {
            if (!old.equals(discordId)) displaced.add(old);
        }
        db.transaction(() -> {
            db.update("DELETE FROM links WHERE discord_id = ? OR uuid = ?", discordId, uuid.toString());
            db.update("INSERT INTO links(uuid, discord_id, linked_at) VALUES (?, ?, ?)",
                    uuid.toString(), discordId, Instant.now().getEpochSecond());
        });
        nameCache.clear();
    }

    /** Discord accounts whose link was replaced by a newer one since the last call (they should lose the Linked role). */
    public synchronized java.util.Set<String> drainDisplaced() {
        java.util.Set<String> copy = new java.util.HashSet<>(displaced);
        displaced.clear();
        return copy;
    }

    /** Every linked Discord account (for {@code /linkedrole sync}). */
    public synchronized List<String> allLinkedDiscordIds() {
        return db.query("SELECT discord_id FROM links", row -> row.getString(1));
    }

    public synchronized void unlink(UUID uuid) {
        db.update("DELETE FROM links WHERE uuid = ?", uuid.toString());
        nameCache.clear();
    }

    public synchronized UUID getUuidByDiscordId(String discordId) {
        String uuid = db.queryOne("SELECT uuid FROM links WHERE discord_id = ?", row -> row.getString(1), discordId);
        return uuid == null ? null : UUID.fromString(uuid);
    }

    public synchronized String getDiscordId(UUID uuid) {
        return db.queryOne("SELECT discord_id FROM links WHERE uuid = ?", row -> row.getString(1), uuid.toString());
    }

    public synchronized UUID getUuidByUsername(String name) {
        String uuid = db.queryOne("SELECT uuid FROM players WHERE name = ? COLLATE NOCASE ORDER BY updated_at DESC LIMIT 1",
                row -> row.getString(1), name);
        return uuid == null ? null : UUID.fromString(uuid);
    }

    public synchronized String getUsername(UUID uuid) {
        return db.queryOne("SELECT name FROM players WHERE uuid = ?", row -> row.getString(1), uuid.toString());
    }

    /**
     * The linked player's latest Minecraft name for a Discord user, or null if they are not linked.
     * Cached in memory (including "not linked") so chat relaying does not hit the database per message.
     * Safe to call from JDA threads.
     */
    public String getMinecraftNameByDiscordId(String discordId) {
        String cached = nameCache.get(discordId);
        if (cached != null) return cached.isEmpty() ? null : cached;
        String name = loadMinecraftName(discordId);
        if (nameCache.size() >= NAME_CACHE_MAX) nameCache.clear();
        nameCache.put(discordId, name == null ? "" : name);
        return name;
    }

    private synchronized String loadMinecraftName(String discordId) {
        return db.queryOne("SELECT p.name FROM links l JOIN players p ON p.uuid = l.uuid WHERE l.discord_id = ?",
                row -> row.getString(1), discordId);
    }

    private void purgeExpired() {
        Instant now = Instant.now();
        pendingCodes.values().removeIf(p -> p.expires().isBefore(now));
        pendingDiscordCodes.values().removeIf(p -> p.expires().isBefore(now));
    }
}
