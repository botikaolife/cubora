package com.mcserver.discordbot.game.gameevent;

import com.mcserver.discordbot.compat.ServerCompat;
import com.mcserver.discordbot.game.SavedLocation;
import com.mcserver.discordbot.game.util.Places;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.PiglinAbstract;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** One strong monster at a place. Players are ranked by the damage they did. It is never saved, so a restart removes it. */
final class BossRunner extends Runner {

    private static final double LEASH = 32;
    private static final double SEEN = 64;
    private static final int HELPERS = 3;

    private LivingEntity boss;
    private final Set<Entity> helpers = new HashSet<>();
    private Location home;
    private Chunk kept;
    private BossBar bar;
    private double health;
    /** Quarters of its health the boss has lost and called helpers for. */
    private int called;
    private boolean stopped;

    BossRunner(GameEvent event, EventsModule events) {
        super(event, events);
    }

    @Override
    String start() {
        SavedLocation place = Places.read(event.option("place"));
        home = place == null ? null : place.toLocation();
        if (home == null) return "its world is not loaded";
        if (home.getWorld().getDifficulty() == org.bukkit.Difficulty.PEACEFUL) return "monsters can't live in a peaceful world";
        kept = home.getChunk();
        kept.addPluginChunkTicket(events.plugin());
        Entity e = spawn(event.option("mob"), home);
        if (!(e instanceof LivingEntity living) || !living.isValid()) {
            if (e != null) e.remove();
            stop();
            return "something stops monsters from appearing there";
        }
        boss = living;
        AttributeInstance max = boss.getAttribute(ServerCompat.maxHealth());
        if (max != null) max.setBaseValue(event.number("health"));
        health = max == null ? boss.getHealth() : max.getValue();
        boss.setHealth(health);
        boss.customName(Component.text(event.title, NamedTextColor.RED));
        boss.setCustomNameVisible(true);
        boss.setGlowing(true);
        bar = Bukkit.createBossBar(event.title, BarColor.RED, BarStyle.SEGMENTED_10);
        events.tellAll("§c" + event.title + "§7 has appeared at " + at(home) + "!");
        return null;
    }

    private Entity spawn(String mob, Location at) {
        Entity e = at.getWorld().spawnEntity(at, EntityType.valueOf(mob.toUpperCase(Locale.ROOT)), CreatureSpawnEvent.SpawnReason.CUSTOM);
        e.setPersistent(false);
        if (e instanceof LivingEntity l) {
            l.setRemoveWhenFarAway(false);
            l.setCanPickupItems(false);
        }
        if (e instanceof Ageable a) a.setAdult();
        if (e instanceof PiglinAbstract p) p.setImmuneToZombification(true);
        return e;
    }

    @Override
    void second() {
        if (boss == null || stopped) return;
        if (!boss.isValid()) {
            events.cancel(event, "the boss disappeared");
            return;
        }
        boss.setFireTicks(0); // daylight must not beat it
        if (boss.getWorld() != home.getWorld() || boss.getLocation().distanceSquared(home) > LEASH * LEASH) boss.teleport(home);
        bar.setProgress(Math.max(0, Math.min(1, boss.getHealth() / health)));
        for (Player p : Bukkit.getOnlinePlayers()) {
            boolean near = p.getWorld() == home.getWorld() && p.getLocation().distanceSquared(boss.getLocation()) < SEEN * SEEN;
            if (near && !bar.getPlayers().contains(p)) bar.addPlayer(p);
            else if (!near && bar.getPlayers().contains(p)) bar.removePlayer(p);
        }
        int lost = (int) ((1 - boss.getHealth() / health) * 4);
        if (lost > called && lost < 4) {
            called = lost;
            for (int i = 0; i < HELPERS; i++) {
                Entity e = spawn(event.option("mob"), boss.getLocation());
                if (e == null) continue;
                helpers.add(e);
                if (e instanceof Mob m && boss instanceof Mob b && b.getTarget() != null) m.setTarget(b.getTarget());
            }
        }
    }

    private static Player attacker(Entity damager) {
        if (damager instanceof Player p) return p;
        return damager instanceof Projectile shot && shot.getShooter() instanceof Player p ? p : null;
    }

    @Override
    void damaged(EntityDamageByEntityEvent e) {
        if (e.getEntity() != boss || stopped) return;
        Player p = attacker(e.getDamager());
        // Damage beyond what it had left does not count.
        if (p != null && counts(p)) event.score(p.getUniqueId(), p.getName(), Math.max(1, Math.round(Math.min(e.getFinalDamage(), boss.getHealth()))));
    }

    @Override
    void died(Entity entity) {
        if (entity == boss && !stopped) events.finish(event, !event.ranking().isEmpty(), event.title + " was beaten");
    }

    @Override
    void timeUp() {
        events.finish(event, false, event.title + " got away");
    }

    @Override
    boolean owns(Entity entity) {
        return entity == boss || helpers.contains(entity);
    }

    @Override
    void stop() {
        stopped = true;
        if (bar != null) bar.removeAll();
        if (boss != null && !boss.isDead()) boss.remove();
        for (Entity e : helpers) e.remove();
        helpers.clear();
        if (kept != null) kept.removePluginChunkTicket(events.plugin());
    }
}
