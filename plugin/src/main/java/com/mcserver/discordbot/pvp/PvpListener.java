package com.mcserver.discordbot.pvp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Stops player-vs-player harm when either side has PvP turned off. {@link PvpShield} says what counts as harm.
 *
 * The attacker is told on the action bar (or in chat when {@code pvp.action-bar} is off).
 */
public class PvpListener extends PvpShield {

    private final PvpStore store;
    private final PvpCooldown cooldown;
    private final boolean actionBar;

    public PvpListener(PvpStore store) {
        this(store, null, true);
    }

    public PvpListener(PvpStore store, PvpCooldown cooldown, boolean actionBar) {
        this.store = store;
        this.cooldown = cooldown;
        this.actionBar = actionBar;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        store.loadAsync(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        store.unload(event.getPlayer().getUniqueId());
        if (cooldown != null) cooldown.forget(event.getPlayer().getUniqueId());
    }

    @Override
    protected boolean blocks(Player attacker, Player victim) {
        return PvpRules.blocksHit(store.isEnabled(attacker.getUniqueId()), store.isEnabled(victim.getUniqueId()));
    }

    @Override
    protected void warn(Player attacker, Player victim) {
        boolean attackerOff = !store.isEnabled(attacker.getUniqueId());
        Component text = attackerOff
                ? Component.text("You have PvP turned off. Use /pvp on to fight other players.", NamedTextColor.RED)
                : Component.text(victim.getName() + " has PvP turned off.", NamedTextColor.RED);
        if (actionBar) {
            attacker.sendActionBar(text);
        } else {
            attacker.sendMessage(text);
        }
    }
}
