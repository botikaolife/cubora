package com.mcserver.discordbot.game.arena;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.UUID;

/** One flag of a capture the flag match: at home, on someone's head or lying where that player was beaten. */
final class Flag {

    /** Marks the item in the world, so nothing but the game picks it up. */
    static final String TAG = "minecord_flag";
    private static final double REACH = 1.3;

    final Side side;
    private final Location home;
    private Location at;
    private UUID carrier;
    /** Tick at which a dropped flag goes home by itself. */
    private int backAt;
    private Item shown;

    Flag(Side side, Location home) {
        this.side = side;
        this.home = home;
        this.at = home;
    }

    UUID carrier() {
        return carrier;
    }

    boolean isHome() {
        return carrier == null && at == home;
    }

    boolean touches(Location who) {
        return carrier == null && who.getWorld() == at.getWorld() && Math.abs(who.getX() - at.getX()) < REACH && Math.abs(who.getZ() - at.getZ()) < REACH && Math.abs(who.getY() - at.getY()) < 2;
    }

    private ItemStack banner() {
        return new ItemStack(Material.valueOf(side.name() + "_BANNER"));
    }

    void goHome(Player from) {
        release(from);
        at = home;
    }

    void take(Player p) {
        hide();
        carrier = p.getUniqueId();
        p.getInventory().setItem(EquipmentSlot.HEAD, banner());
        p.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, PotionEffect.INFINITE_DURATION, 0, false, false));
    }

    void drop(Player from, Location where, int until) {
        release(from);
        at = where;
        backAt = until;
    }

    private void release(Player from) {
        if (carrier != null && from != null) {
            from.removePotionEffect(PotionEffectType.GLOWING);
            from.getInventory().setItem(EquipmentSlot.HEAD, Match.helmet(side.other()));
        }
        carrier = null;
        hide();
    }

    /** Keeps the item standing where the flag is. True when a dropped flag went home just now. */
    boolean tick(int now) {
        if (carrier != null) return false;
        boolean back = at != home && now >= backAt;
        if (back) goHome(null);
        if (shown == null || !shown.isValid()) show();
        else if (shown.getLocation().distanceSquared(at) > 0.1) {
            shown.setVelocity(new Vector());
            shown.teleport(at);
        }
        return back;
    }

    private void show() {
        shown = at.getWorld().dropItem(at, banner(), i -> {
            i.setGravity(false);
            i.setVelocity(new Vector());
            i.setCanPlayerPickup(false);
            i.setCanMobPickup(false);
            i.setUnlimitedLifetime(true);
            i.setInvulnerable(true);
            i.setPersistent(false);
            i.setGlowing(true);
            i.addScoreboardTag(TAG);
            i.customName(LegacyComponentSerializer.legacySection().deserialize(side.shown() + " flag"));
            i.setCustomNameVisible(true);
        });
    }

    void hide() {
        if (shown != null) shown.remove();
        shown = null;
    }

    static boolean is(Entity e) {
        return e.getScoreboardTags().contains(TAG);
    }
}
