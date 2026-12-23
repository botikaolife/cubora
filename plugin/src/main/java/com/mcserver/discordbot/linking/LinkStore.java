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
 * Pending link codes live in memory only (they expire after a few minutes anyway). Every link, unlink and
 * replacement is kept in {@code mc_link_history}.
 */
public class LinkStore {

    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final long ATTEMPT_WINDOW_SECONDS = 600;
    private static final int MAX_ISSUED_CODES = 5;

    /** The owner's linking rules, read each time so a changed setting applies at once. */
    public interface Policy {
        /** False while the accounts module is off: no new links (existing ones keep working). */
        default boolean open() { return true; }

        /** How long a link code works. */
        default long codeSeconds() { return 300; }

        /** How long after linking an account must wait before it can be linked to somebody else (0 = no wait). */
        default long relinkCooldownSeconds() { return 0; }
    }

    public enum Outcome { LINKED, BAD_CODE, COOLDOWN, CLOSED }

    /** Result of redeeming a code. {@code waitSeconds} is set for COOLDOWN; the ids are set for LINKED. */
    public record Redeemed(Outcome outcome, UUID uuid, String discordId, long waitSeconds) {
        public boolean ok() { return outcome == Outcome.LINKED; }
    }

    /** One line of the link history. */
    public record HistoryRow(long id, UUID uuid, String discordId, String action, String actor, long at) { }

    private final Database db;
    private final SecureRandom random = new SecureRandom();

    private record PendingCode(UUID uuid, Instant expires) { }

    private record PendingDiscordCode(String discordId, Instant expires) { }

    private final Map<String, PendingCode> pendingCodes = new HashMap<>();
    private final Map<String, PendingDiscordCode> pendingDiscordCodes = new HashMap<>();
    private final Map<String, Deque<Instant>> failedAttempts = new HashMap<>();
    private final Map<String, Deque<Instant>> issuedCodes = new HashMap<>();
    private volatile Policy policy = new Policy() { };

    /** Discord accounts that lost their link because someone else took over the player (or the Discord account moved). */
    private final java.util.Set<String> displaced = new java.util.HashSet<>();

    /** Discord id -> Minecraft name; an empty string means "known to be unlinked". Cleared on link, unlink and name changes. */
    private static final int NAME_CACHE_MAX = 5000;
    private final Map<String, String> nameCache = new ConcurrentHashMap<>();

    public LinkStore(Database db) {
        this.db = db;
    }

    public void setPolicy(Policy policy) {
        this.policy = policy;
    }

    public Policy policy() {
        return policy;
    }

    /**
     * Counts one code request for this player or Discord account. False when it already asked for
     * {@value #MAX_ISSUED_CODES} codes in the last ten minutes; no code should be made then.
     */
    public synchronized boolean mayIssueCode(String key) {
        Instant now = Instant.now();
        issuedCodes.values().removeIf(q -> q.isEmpty() || q.peekLast().isBefore(now.minusSeconds(ATTEMPT_WINDOW_SECONDS)));
        Deque<Instant> q = issuedCodes.computeIfAbsent(key, k -> new ArrayDeque<>());
        while (!q.isEmpty() && q.peekFirst().isBefore(now.minusSeconds(ATTEMPT_WINDOW_SECONDS))) q.pollFirst();
        if (q.size() >= MAX_ISSUED_CODES) return false;
        q.addLast(now);
        return true;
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
        pendingDiscordCodes.put(code, new PendingDiscordCode(discordId, Instant.now().plusSeconds(policy.codeSeconds())));
        return code;
    }

    /**
     * Redeems a Discord-issued code for an in-game player. Returns the Discord ID that is now
     * linked, or null if the code is unknown/expired. Failed attempts count per player UUID.
     */
    public synchronized String redeemDiscordCode(String code, UUID uuid, String name) {
        return redeemFromMinecraft(code, uuid, name).discordId();
    }

    /** {@link #redeemDiscordCode} with the reason when nothing was linked. */
    public synchronized Redeemed redeemFromMinecraft(String code, UUID uuid, String name) {
        if (!policy.open()) return new Redeemed(Outcome.CLOSED, null, null, 0);
        purgeExpired();
        String key = uuid.toString();
        PendingDiscordCode pending = pendingDiscordCodes.remove(code);
        if (pending == null) {
            failedAttempts.computeIfAbsent(key, k -> new ArrayDeque<>()).addLast(Instant.now());
            return new Redeemed(Outcome.BAD_CODE, null, null, 0);
        }
        failedAttempts.remove(key);
        long wait = relinkWait(uuid, pending.discordId());
        if (wait > 0) return new Redeemed(Outcome.COOLDOWN, null, null, wait);
        recordPlayer(uuid, name);
        link(uuid, pending.discordId());
        return new Redeemed(Outcome.LINKED, uuid, pending.discordId(), 0);
    }

    /** Creates a fresh 6-digit code for the player, replacing any earlier one. */
    public synchronized String createLinkCode(UUID uuid) {
        purgeExpired();
        pendingCodes.values().removeIf(p -> p.uuid().equals(uuid));
        String code;
        do {
            code = String.format("%06d", random.nextInt(1_000_000));
        } while (pendingCodes.containsKey(code));
        pendingCodes.put(code, new PendingCode(uuid, Instant.now().plusSeconds(policy.codeSeconds())));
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
        return redeemFromDiscord(code, discordId).uuid();
    }

    /** {@link #redeemCode} with the reason when nothing was linked. */
    public synchronized Redeemed redeemFromDiscord(String code, String discordId) {
        if (!policy.open()) return new Redeemed(Outcome.CLOSED, null, null, 0);
        purgeExpired();
        PendingCode pending = pendingCodes.remove(code);
        if (pending == null) {
            failedAttempts.computeIfAbsent(discordId, k -> new ArrayDeque<>()).addLast(Instant.now());
            return new Redeemed(Outcome.BAD_CODE, null, null, 0);
        }
        failedAttempts.remove(discordId);
        long wait = relinkWait(pending.uuid(), discordId);
        if (wait > 0) return new Redeemed(Outcome.COOLDOWN, null, null, wait);
        link(pending.uuid(), discordId);
        return new Redeemed(Outcome.LINKED, pending.uuid(), discordId, 0);
    }

    /** Seconds before this pair may be linked; 0 = now. Reads the history of both accounts. */
    public synchronized long relinkWait(UUID uuid, String discordId) {
        long cooldown = policy.relinkCooldownSeconds();
        if (cooldown <= 0) return 0;
        long now = Instant.now().getEpochSecond();
        return Math.max(LinkRules.relinkWait(history(uuid, 20), uuid, discordId, now, cooldown),
                LinkRules.relinkWait(historyOf(discordId, 20), uuid, discordId, now, cooldown));
    }

    /** Newest first. */
    public List<HistoryRow> history(UUID uuid, int limit) {
        return db.query("SELECT id, uuid, discord_id, action, actor, created_at FROM mc_link_history WHERE uuid = ? ORDER BY id DESC LIMIT ?",
                LinkStore::historyRow, uuid.toString(), limit);
    }

    /** Newest first. */
    public List<HistoryRow> historyOf(String discordId, int limit) {
        return db.query("SELECT id, uuid, discord_id, action, actor, created_at FROM mc_link_history WHERE discord_id = ? ORDER BY id DESC LIMIT ?",
                LinkStore::historyRow, discordId, limit);
    }

    private static HistoryRow historyRow(java.sql.ResultSet r) throws java.sql.SQLException {
        return new HistoryRow(r.getLong(1), UUID.fromString(r.getString(2)), r.getString(3), r.getString(4), r.getString(5), r.getLong(6));
    }

    private void writeHistory(String uuid, String discordId, String action, String actor, long at) {
        db.update("INSERT INTO mc_link_history(uuid, discord_id, action, actor, created_at) VALUES (?, ?, ?, ?, ?)",
                uuid, discordId, action, actor, at);
    }

    private void link(UUID uuid, String discordId) {
        // One-to-one: drop any other link involving this player or this Discord account.
        List<String[]> previous = db.query("SELECT discord_id, uuid FROM links WHERE uuid = ? OR discord_id = ?",
                row -> new String[] {row.getString(1), row.getString(2)}, uuid.toString(), discordId);
        for (String[] old : previous) {
            if (!old[0].equals(discordId)) displaced.add(old[0]);
        }
        long now = Instant.now().getEpochSecond();
        db.transaction(() -> {
            for (String[] old : previous) {
                if (!old[0].equals(discordId) || !old[1].equals(uuid.toString())) writeHistory(old[1], old[0], "REPLACED", "self", now);
            }
            writeHistory(uuid.toString(), discordId, "LINK", "self", now);
            db.update("DELETE FROM links WHERE discord_id = ? OR uuid = ?", discordId, uuid.toString());
            db.update("INSERT INTO links(uuid, discord_id, linked_at) VALUES (?, ?, ?)",
                    uuid.toString(), discordId, now);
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

    /** The player (or their Discord account) removes the link themselves. */
    public void unlink(UUID uuid) {
        unlink(uuid, "UNLINK", "self");
    }

    /** Staff remove a link. This also ends the relink wait of both accounts, so a wrong link can be put right at once. */
    public void staffUnlink(UUID uuid, String actor) {
        unlink(uuid, "STAFF_UNLINK", actor);
    }

    private synchronized void unlink(UUID uuid, String action, String actor) {
        String discordId = getDiscordId(uuid);
        db.transaction(() -> {
            if (discordId != null) writeHistory(uuid.toString(), discordId, action, actor, Instant.now().getEpochSecond());
            db.update("DELETE FROM links WHERE uuid = ?", uuid.toString());
        });
        // A code made before the unlink must not bring the link back.
        pendingCodes.values().removeIf(p -> p.uuid().equals(uuid));
        if (discordId != null) pendingDiscordCodes.values().removeIf(p -> p.discordId().equals(discordId));
        nameCache.clear();
    }

    /** Unix seconds of the current link, or 0 when not linked. */
    public synchronized long linkedAt(UUID uuid) {
        Long at = db.queryOne("SELECT linked_at FROM links WHERE uuid = ?", row -> row.getLong(1), uuid.toString());
        return at == null ? 0 : at;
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
