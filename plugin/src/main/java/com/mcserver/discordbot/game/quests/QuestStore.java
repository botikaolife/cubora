package com.mcserver.discordbot.game.quests;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.economy.EconomyStore;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Daily quest progress. Completing a quest marks it and pays its money in one transaction; a quest completes at most
 * once per player and day ({@code completed_at} is set only while it is null). Blocking: database thread only.
 */
public class QuestStore {

    /** {progress, completed (0/1)} per quest id. */
    public record State(long progress, boolean completed) { }

    private final Database db;
    private final EconomyStore economy;

    public QuestStore(Database db, EconomyStore economy) {
        this.db = db;
        this.economy = economy;
    }

    public Map<String, State> progress(UUID uuid, long day) {
        Map<String, State> out = new HashMap<>();
        for (Object[] r : db.query("SELECT quest_id, progress, completed_at FROM mc_quest_progress WHERE uuid = ? AND day = ?",
                row -> new Object[]{row.getString(1), row.getLong(2), row.getObject(3)}, uuid.toString(), day)) {
            out.put((String) r[0], new State((Long) r[1], r[2] != null));
        }
        return out;
    }

    /** Adds progress; returns true when this call completed the quest (and paid it). */
    public boolean advance(UUID uuid, long day, QuestCatalog.Quest quest, long delta, long now) {
        boolean[] done = {false};
        db.transaction(() -> {
            db.update("INSERT INTO mc_quest_progress(uuid, day, quest_id, progress) VALUES (?,?,?,0) ON CONFLICT DO NOTHING",
                    uuid.toString(), day, quest.id());
            db.update("UPDATE mc_quest_progress SET progress = MIN(?, progress + ?) WHERE uuid = ? AND day = ? AND quest_id = ? AND completed_at IS NULL",
                    quest.count(), delta, uuid.toString(), day, quest.id());
            int completed = db.update("UPDATE mc_quest_progress SET completed_at = ? WHERE uuid = ? AND day = ? AND quest_id = ?"
                    + " AND completed_at IS NULL AND progress >= ?", now, uuid.toString(), day, quest.id(), quest.count());
            if (completed == 1) {
                if (quest.cents() > 0 && !economy.depositWithin(uuid, quest.cents(), "QUEST", "system", "Quest " + quest.id()).ok()) {
                    throw new IllegalStateException("balance is full"); // stays incomplete; finishing it again later pays
                }
                done[0] = true;
            }
        });
        return done[0];
    }
}
