package com.mcserver.discordbot.game.plot;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.mode.Grid;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Plots and who may build on them. Blocking: database thread only. */
public class PlotStore {

    public record Plot(Grid.Cell cell, UUID owner, String ownerName, long createdAt, Map<UUID, String> trusted) { }

    private final Database db;

    public PlotStore(Database db) {
        this.db = db;
    }

    public List<Plot> all() {
        Map<Grid.Cell, Map<UUID, String>> trust = new HashMap<>();
        db.query("SELECT px, pz, uuid, name FROM mc_plot_trust", r -> trust.computeIfAbsent(new Grid.Cell(r.getInt(1), r.getInt(2)), k -> new HashMap<>())
                .put(UUID.fromString(r.getString(3)), r.getString(4)));
        return db.query("SELECT px, pz, owner_uuid, owner_name, created_at FROM mc_plots ORDER BY created_at, px, pz", r -> {
            Grid.Cell cell = new Grid.Cell(r.getInt(1), r.getInt(2));
            return new Plot(cell, UUID.fromString(r.getString(3)), r.getString(4), r.getLong(5), trust.getOrDefault(cell, new HashMap<>()));
        });
    }

    /** False when the plot is already taken. */
    public boolean add(Plot p) {
        return db.update("INSERT OR IGNORE INTO mc_plots(px, pz, owner_uuid, owner_name, created_at) VALUES (?,?,?,?,?)",
                p.cell().x(), p.cell().z(), p.owner().toString(), p.ownerName(), p.createdAt()) > 0;
    }

    /** Gives a plot to someone else; the trust list of the old owner is dropped with it. */
    public void setOwner(Grid.Cell c, UUID owner, String name) {
        db.transaction(() -> {
            db.update("UPDATE mc_plots SET owner_uuid = ?, owner_name = ? WHERE px = ? AND pz = ?", owner.toString(), name, c.x(), c.z());
            db.update("DELETE FROM mc_plot_trust WHERE px = ? AND pz = ?", c.x(), c.z());
        });
    }

    public void remove(Grid.Cell c) {
        db.transaction(() -> {
            db.update("DELETE FROM mc_plots WHERE px = ? AND pz = ?", c.x(), c.z());
            db.update("DELETE FROM mc_plot_trust WHERE px = ? AND pz = ?", c.x(), c.z());
        });
    }

    public void trust(Grid.Cell c, UUID who, String name) {
        db.update("INSERT INTO mc_plot_trust(px, pz, uuid, name) VALUES (?,?,?,?) ON CONFLICT(px, pz, uuid) DO UPDATE SET name = excluded.name",
                c.x(), c.z(), who.toString(), name);
    }

    public void untrust(Grid.Cell c, UUID who) {
        db.update("DELETE FROM mc_plot_trust WHERE px = ? AND pz = ? AND uuid = ?", c.x(), c.z(), who.toString());
    }
}
