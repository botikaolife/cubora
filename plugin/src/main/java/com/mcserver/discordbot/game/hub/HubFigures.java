package com.mcserver.discordbot.game.hub;

import com.mcserver.discordbot.compat.ServerCompat;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The entities of the hub: figures and floating texts. None of them is ever saved with the world, so nothing is left
 * behind or doubled after a crash; whatever is missing is put back. Main thread.
 */
final class HubFigures {

    /** @param look null for a text alone @param text lines with § colours, above the figure or at the place itself */
    record Wanted(String key, Location at, String look, String text) { }

    private static final class Shown {
        String look;
        Location at;
        String text;
        LivingEntity body;
        TextDisplay label;
    }

    private static final double SEES = 8;
    private static final Set<String> NOT = Set.of("player", "ender_dragon", "wither", "giant", "warden", "elder_guardian");

    private final Map<String, Shown> shown = new HashMap<>();
    private final Map<UUID, String> bodies = new HashMap<>();

    /** The kind of mob a word names, or null when it can't be a figure here. */
    static EntityType look(String word) {
        String id = word.toLowerCase(Locale.ROOT);
        EntityType type = EntityType.fromName(id.startsWith("minecraft:") ? id.substring(10) : id);
        return type == null || NOT.contains(id) || !type.isSpawnable() || type.getEntityClass() == null || !LivingEntity.class.isAssignableFrom(type.getEntityClass()) ? null : type;
    }

    static List<String> looks() {
        List<String> out = new ArrayList<>();
        for (EntityType t : EntityType.values()) if (t != EntityType.UNKNOWN && look(t.getKey().getKey()) != null) out.add(t.getKey().getKey());
        return out;
    }

    /** The key of the figure an entity belongs to, or null. */
    String keyOf(Entity e) {
        return bodies.get(e.getUniqueId());
    }

    /** Makes the world look like the list. */
    void show(List<Wanted> wanted) {
        Map<String, Wanted> byKey = new HashMap<>();
        for (Wanted w : wanted) byKey.put(w.key(), w);
        for (String key : List.copyOf(shown.keySet())) if (!byKey.containsKey(key)) remove(key);
        for (Wanted w : wanted) {
            World world = w.at().getWorld();
            if (world == null || !world.isChunkLoaded(w.at().getBlockX() >> 4, w.at().getBlockZ() >> 4)) continue;
            Shown s = shown.get(w.key());
            if (s != null && (!w.at().equals(s.at) || !java.util.Objects.equals(w.look(), s.look))) {
                remove(w.key());
                s = null;
            }
            if (s == null) {
                s = new Shown();
                s.at = w.at();
                s.look = w.look();
                shown.put(w.key(), s);
            }
            if (w.look() != null && (s.body == null || !s.body.isValid())) {
                if (s.body != null) bodies.remove(s.body.getUniqueId());
                s.body = body(w);
                if (s.body != null) bodies.put(s.body.getUniqueId(), w.key());
            }
            if (s.label == null || !s.label.isValid()) {
                double up = s.body == null ? 0 : s.body.getHeight() + 0.3;
                s.label = world.spawn(w.at().clone().add(0, up, 0), TextDisplay.class);
                s.label.setPersistent(false);
                s.label.setBillboard(Display.Billboard.CENTER);
                s.label.setLineWidth(w.look() == null ? 220 : 130);
                s.text = null;
            }
            if (!w.text().equals(s.text)) {
                s.text = w.text();
                s.label.text(LegacyComponentSerializer.legacySection().deserialize(w.text()));
            }
        }
    }

    private static LivingEntity body(Wanted w) {
        EntityType type = look(w.look());
        if (type == null || !(w.at().getWorld().spawnEntity(w.at(), type) instanceof LivingEntity e)) return null;
        e.setPersistent(false);
        e.setRemoveWhenFarAway(false);
        e.setAI(false);
        e.setInvulnerable(true);
        e.setSilent(true);
        e.setCollidable(false);
        e.setGravity(false);
        e.setCanPickupItems(false);
        if (e instanceof Ageable a) a.setAdult();
        if (e instanceof ArmorStand stand) stand.setArms(true);
        for (Entity rider : e.getPassengers()) rider.remove();
        if (e.getEquipment() != null) e.getEquipment().clear();
        ServerCompat.statue(e);
        return e;
    }

    /** Figures look at the nearest player. */
    void look() {
        for (Shown s : shown.values()) {
            if (s.body == null || !s.body.isValid()) continue;
            Player near = null;
            double best = SEES * SEES;
            for (Player p : s.at.getWorld().getPlayers()) {
                double d = p.getLocation().distanceSquared(s.at);
                if (d < best && !p.isInvisible()) {
                    best = d;
                    near = p;
                }
            }
            float yaw = s.at.getYaw();
            float pitch = 0;
            if (near != null) {
                Location to = s.body.getEyeLocation();
                to.setDirection(near.getEyeLocation().subtract(to).toVector());
                yaw = to.getYaw();
                pitch = Math.max(-35, Math.min(35, to.getPitch()));
            }
            Location now = s.body.getLocation();
            float turn = ((yaw - now.getYaw()) % 360 + 540) % 360 - 180;
            if (Math.abs(turn) < 2 && Math.abs(pitch - now.getPitch()) < 2) continue;
            s.body.setRotation(now.getYaw() + turn * 0.6f, pitch);
        }
    }

    private void remove(String key) {
        Shown s = shown.remove(key);
        if (s == null) return;
        if (s.body != null) {
            bodies.remove(s.body.getUniqueId());
            s.body.remove();
        }
        if (s.label != null) s.label.remove();
    }

    void clear() {
        for (String key : List.copyOf(shown.keySet())) remove(key);
    }
}
