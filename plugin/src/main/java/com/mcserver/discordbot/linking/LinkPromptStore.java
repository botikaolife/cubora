package com.mcserver.discordbot.linking;

import com.mcserver.discordbot.db.Database;

import java.time.Instant;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Remembers which players chose "Skip" on the join link prompt, in the
 * {@code link_prompt} table. A skipped player is never prompted again until
 * they run {@code /link} themselves, which clears the flag.
 */
public class LinkPromptStore {

    private final Database db;

    public LinkPromptStore(Database db) {
        this.db = db;
    }

    public boolean isSkipped(UUID uuid) {
        return db.queryOne("SELECT 1 FROM link_prompt WHERE uuid = ?", row -> row.getInt(1), uuid.toString()) != null;
    }

    public void skip(UUID uuid) {
        db.update("INSERT INTO link_prompt(uuid, skipped_at) VALUES (?, ?)"
                        + " ON CONFLICT(uuid) DO UPDATE SET skipped_at = excluded.skipped_at",
                uuid.toString(), Instant.now().getEpochSecond());
    }

    public void clearSkip(UUID uuid) {
        db.update("DELETE FROM link_prompt WHERE uuid = ?", uuid.toString());
    }

    /** True when the player has no link and has not skipped. */
    public boolean shouldPrompt(LinkStore links, UUID uuid) {
        return links.getDiscordId(uuid) == null && !isSkipped(uuid);
    }

    // The *Async variants never touch disk on the calling thread (use them from the Bukkit main thread).

    public void skipAsync(UUID uuid) {
        db.async(() -> skip(uuid));
    }

    public void clearSkipAsync(UUID uuid) {
        db.async(() -> clearSkip(uuid));
    }

    /** Runs the check on the database thread and hands the answer to {@code result} on that same thread. */
    public void shouldPromptAsync(LinkStore links, UUID uuid, Consumer<Boolean> result) {
        db.async(() -> result.accept(shouldPrompt(links, uuid)));
    }
}
