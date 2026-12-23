package com.mcserver.discordbot.game.friend;

import com.mcserver.discordbot.db.Database;

import java.util.UUID;

/** Friendships and friend requests on disk. Blocking: database thread only. */
public class FriendStore {

    private final Database db;

    public FriendStore(Database db) {
        this.db = db;
    }

    /** Everything, as a new book. Requests older than {@code requestsSince} are removed first. */
    public FriendBook load(long requestsSince) {
        FriendBook book = new FriendBook();
        db.update("DELETE FROM mc_friend_requests WHERE created_at < ?", requestsSince);
        db.query("SELECT a_uuid, b_uuid FROM mc_friends ORDER BY created_at, rowid", r -> {
            book.befriend(UUID.fromString(r.getString(1)), UUID.fromString(r.getString(2)));
            return 0;
        });
        db.query("SELECT from_uuid, to_uuid, created_at FROM mc_friend_requests ORDER BY created_at, rowid", r -> {
            book.request(UUID.fromString(r.getString(1)), UUID.fromString(r.getString(2)), r.getLong(3));
            return 0;
        });
        db.query("SELECT uuid, name FROM players WHERE uuid IN (SELECT a_uuid FROM mc_friends UNION SELECT b_uuid FROM mc_friends"
                + " UNION SELECT from_uuid FROM mc_friend_requests UNION SELECT to_uuid FROM mc_friend_requests)", r -> {
            book.name(UUID.fromString(r.getString(1)), r.getString(2));
            return 0;
        });
        return book;
    }

    public void request(UUID from, UUID to, long now) {
        db.update("INSERT INTO mc_friend_requests(from_uuid, to_uuid, created_at) VALUES (?,?,?) ON CONFLICT(from_uuid, to_uuid) DO NOTHING",
                from.toString(), to.toString(), now);
    }

    public void unrequest(UUID from, UUID to) {
        db.update("DELETE FROM mc_friend_requests WHERE from_uuid = ? AND to_uuid = ?", from.toString(), to.toString());
    }

    /** One row per pair, whoever asked, so the two sides can never disagree. */
    public void befriend(UUID a, UUID b, long now) {
        db.transaction(() -> {
            unrequest(a, b);
            unrequest(b, a);
            db.update("INSERT INTO mc_friends(a_uuid, b_uuid, created_at) VALUES (?,?,?) ON CONFLICT(a_uuid, b_uuid) DO NOTHING",
                    first(a, b), second(a, b), now);
        });
    }

    public void unfriend(UUID a, UUID b) {
        db.update("DELETE FROM mc_friends WHERE a_uuid = ? AND b_uuid = ?", first(a, b), second(a, b));
    }

    private static String first(UUID a, UUID b) {
        return a.toString().compareTo(b.toString()) < 0 ? a.toString() : b.toString();
    }

    private static String second(UUID a, UUID b) {
        return first(a, b).equals(a.toString()) ? b.toString() : a.toString();
    }
}
