package com.mcserver.discordbot.guild.cases;

import com.mcserver.discordbot.db.Database;

import java.util.List;

/** Staff notes on a moderation case ({@code dc_case_notes}); only ever added. */
public class CaseNotes {

    public static final int MAX_NOTE = 1000;

    public record Note(long id, String authorId, String note, long createdAt) { }

    private final Database db;

    public CaseNotes(Database db) {
        this.db = db;
    }

    public void add(String guildId, long caseId, String authorId, String note) {
        String clean = note == null ? "" : note.trim();
        if (clean.length() > MAX_NOTE) clean = clean.substring(0, MAX_NOTE);
        db.update("INSERT INTO dc_case_notes(guild_id, case_id, author_id, note, created_at) VALUES (?, ?, ?, ?, ?)",
                guildId, caseId, authorId, clean, System.currentTimeMillis() / 1000);
    }

    public List<Note> of(String guildId, long caseId) {
        return db.query("SELECT id, author_id, note, created_at FROM dc_case_notes WHERE guild_id = ? AND case_id = ? ORDER BY id",
                r -> new Note(r.getLong(1), r.getString(2), r.getString(3), r.getLong(4)), guildId, caseId);
    }
}
