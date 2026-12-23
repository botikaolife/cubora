package com.mcserver.discordbot.guild.profile;

import com.mcserver.discordbot.db.Database;

/** Community profile fields a member sets themselves, per server ({@code dc_profiles}). */
public class ProfileStore {

    public static final int MAX_BIO = 300;

    public record Profile(String bio, boolean showMinecraft) {
        public static final Profile EMPTY = new Profile("", true);
    }

    private final Database db;

    public ProfileStore(Database db) {
        this.db = db;
    }

    public Profile get(String guildId, String userId) {
        Profile p = db.queryOne("SELECT bio, show_minecraft FROM dc_profiles WHERE guild_id = ? AND user_id = ?",
                r -> new Profile(r.getString(1), r.getInt(2) == 1), guildId, userId);
        return p == null ? Profile.EMPTY : p;
    }

    public void setBio(String guildId, String userId, String bio) {
        db.update("INSERT INTO dc_profiles(guild_id, user_id, bio) VALUES (?, ?, ?)"
                + " ON CONFLICT(guild_id, user_id) DO UPDATE SET bio = excluded.bio", guildId, userId, cleanBio(bio));
    }

    public void setShowMinecraft(String guildId, String userId, boolean show) {
        db.update("INSERT INTO dc_profiles(guild_id, user_id, show_minecraft) VALUES (?, ?, ?)"
                + " ON CONFLICT(guild_id, user_id) DO UPDATE SET show_minecraft = excluded.show_minecraft", guildId, userId, show);
    }

    /** Trimmed, at most {@link #MAX_BIO} characters, without mass mentions. */
    public static String cleanBio(String bio) {
        if (bio == null) return "";
        String clean = bio.replace("@everyone", "@ everyone").replace("@here", "@ here").trim();
        return clean.length() > MAX_BIO ? clean.substring(0, MAX_BIO) : clean;
    }
}
