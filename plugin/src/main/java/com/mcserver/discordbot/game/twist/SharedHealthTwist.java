package com.mcserver.discordbot.game.twist;

import com.mcserver.discordbot.compat.ServerCompat;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;

/** One health bar for everyone: what hurts one hurts all, and when one dies all do. */
final class SharedHealthTwist extends Twist {

    static final Info INFO = Info.of("shared-health", "One health bar", "Everyone shares the same hearts. When one player dies, all do.", "GOLDEN_APPLE", SharedHealthTwist::new)
            .how("If one of you falls, everyone gets hurt. If one of you eats, everyone heals.", "Works best with two or more players.").atLeast(2);

    /** While this class itself changes health, or everybody's death would call for everybody's death. */
    private boolean busy;

    @Override
    protected void enter(Player p) {
        for (Player other : stage.players()) {
            if (other != p && stage.plays(p)) {
                set(p, other.getHealth());
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent e) {
        if (!busy && e.getEntity() instanceof Player p && stage.plays(p)) stage.later(1, () -> follow(p));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHeal(EntityRegainHealthEvent e) {
        if (!busy && e.getEntity() instanceof Player p && stage.plays(p)) stage.later(1, () -> follow(p));
    }

    /** A tick later the health is what armour, golden hearts and totems made of it. */
    private void follow(Player p) {
        if (busy || !p.isOnline() || !stage.has(p.getWorld().getName())) return;
        double health = p.isDead() ? 0 : p.getHealth();
        busy = true;
        try {
            for (Player other : stage.players()) if (other != p) set(other, health);
        } finally {
            busy = false;
        }
        if (health <= 0) stage.tell("§f" + p.getName() + "§7 died, and so did everyone else.");
    }

    private static void set(Player p, double health) {
        AttributeInstance most = p.getAttribute(ServerCompat.maxHealth());
        p.setHealth(Math.max(0, Math.min(health, most == null ? 20 : most.getValue())));
    }
}
