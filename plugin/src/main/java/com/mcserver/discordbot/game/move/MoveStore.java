package com.mcserver.discordbot.game.move;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.SavedLocation;
import com.mcserver.discordbot.game.economy.EconomyStore;

import java.util.LinkedHashMap;
import java.util.Map;

/** Writes another plugin's data into Minecord's tables, all or nothing. Blocking. */
final class MoveStore {

    static final String LEDGER = "IMPORT";

    /** What was written, and what was already there and stayed. */
    record Done(int accounts, int homes, int warps, int kept) { }

    private final Database db;
    private final EconomyStore money;

    MoveStore(Database db, EconomyStore money) {
        this.db = db;
        this.money = money;
    }

    /** @param replace also overwrite balances, homes and warps that Minecord already has */
    Done write(Incoming in, boolean replace, String by, long now) {
        int[] n = new int[4];
        db.transaction(() -> {
            for (Incoming.Person p : in.people) {
                String id = p.id().toString();
                if (p.name() != null && p.name().matches("\\.?[A-Za-z0-9_]{1,16}")) {
                    db.update("INSERT INTO players(uuid, name, updated_at) VALUES (?,?,?) ON CONFLICT(uuid) DO NOTHING", id, p.name(), now);
                }
                if (p.cents() != null) count(n, 0, money.importWithin(p.id(), p.cents(), replace, LEDGER, by, "From " + in.from));
                for (Map.Entry<String, SavedLocation> h : p.homes().entrySet()) {
                    SavedLocation l = h.getValue();
                    count(n, 1, db.update("INSERT INTO homes(uuid, name, world, x, y, z, yaw, pitch, created_at) VALUES (?,?,?,?,?,?,?,?,?)"
                            + " ON CONFLICT(uuid, name) DO " + (replace ? "UPDATE SET world = excluded.world, x = excluded.x, y = excluded.y, z = excluded.z, yaw = excluded.yaw, pitch = excluded.pitch" : "NOTHING"),
                            id, h.getKey(), l.world(), l.x(), l.y(), l.z(), l.yaw(), l.pitch(), now) > 0);
                }
            }
            for (Map.Entry<String, SavedLocation> w : in.warps.entrySet()) {
                SavedLocation l = w.getValue();
                count(n, 2, db.update("INSERT INTO warps(name, world, x, y, z, yaw, pitch, created_by, created_at) VALUES (?,?,?,?,?,?,?,?,?)"
                        + " ON CONFLICT(name) DO " + (replace ? "UPDATE SET world = excluded.world, x = excluded.x, y = excluded.y, z = excluded.z, yaw = excluded.yaw, pitch = excluded.pitch" : "NOTHING"),
                        w.getKey(), l.world(), l.x(), l.y(), l.z(), l.yaw(), l.pitch(), by, now) > 0);
            }
        });
        return new Done(n[0], n[1], n[2], n[3]);
    }

    private static void count(int[] n, int what, boolean written) {
        n[written ? what : 3]++;
    }

    /** The tables that are exported: file name and what goes in it. No Discord ids, addresses, notes or chat. */
    static Map<String, String> exports() {
        Map<String, String> out = new LinkedHashMap<>();
        out.put("players", "SELECT p.uuid, p.name, b.balance AS balance_cents, s.first_join, s.last_seen, s.joins, s.playtime_seconds, s.kills, s.deaths, s.mob_kills"
                + " FROM players p LEFT JOIN balances b ON b.uuid = p.uuid LEFT JOIN player_stats s ON s.uuid = p.uuid ORDER BY p.name, p.uuid");
        out.put("homes", "SELECT uuid, name, world, x, y, z, yaw, pitch FROM homes ORDER BY uuid, name");
        out.put("warps", "SELECT name, world, x, y, z, yaw, pitch FROM warps ORDER BY name");
        out.put("claims", "SELECT world, cx AS chunk_x, cz AS chunk_z, owner_uuid AS owner FROM mc_claims ORDER BY world, cx, cz");
        out.put("clans", "SELECT id, name, tag, bank AS bank_cents, xp, created_at FROM mc_clans ORDER BY id");
        out.put("clan_members", "SELECT clan_id, uuid, role FROM mc_clan_members ORDER BY clan_id, uuid");
        return out;
    }
}
