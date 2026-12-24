package com.mcserver.discordbot.game.twist;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerLevelChangeEvent;

import java.util.Locale;

/**
 * The sounds recorded in the launcher are heard in this world, and everyone who has a recording of their own says "ouch"
 * in their own voice. The module {@code sounds} hands out the pack; a game without a recording for a name stays quiet.
 */
final class VoicesTwist extends Twist {

    static final String ID = "our-sounds";
    static final Info INFO = Info.of(ID, "Our own sounds", "The sounds you recorded: pigs, creepers, and each friend's own ouch.", "NOTE_BLOCK", VoicesTwist::new);

    private void say(Player who, String sound) {
        String name = "cubora:voice." + who.getName().toLowerCase(Locale.ROOT) + "." + sound;
        for (Player p : stage.everyone()) {
            if (p.getWorld() == who.getWorld()) p.playSound(who.getLocation(), name, org.bukkit.SoundCategory.PLAYERS, 1f, 1f);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent e) {
        // Once per hit: burning or drowning would otherwise repeat it every tick.
        if (e.getEntity() instanceof Player p && e.getFinalDamage() > 0 && e.getFinalDamage() < p.getHealth() && p.getNoDamageTicks() <= p.getMaximumNoDamageTicks() / 2) {
            say(p, "hurt");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        say(e.getEntity(), "death");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent e) {
        say(e.getPlayer(), "eat");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onLevel(PlayerLevelChangeEvent e) {
        if (e.getNewLevel() > e.getOldLevel()) say(e.getPlayer(), "level");
    }
}
