package com.mcserver.discordbot.game.hub;

import com.mcserver.discordbot.game.mode.LandGuard;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

/** Nobody changes the ready-made hub, except staff who asked for it with {@code /hub edit}. */
final class HubGuard extends LandGuard {

    private final HubModule hub;

    HubGuard(HubModule hub) {
        this.hub = hub;
    }

    @Override
    protected boolean covers(World world) {
        return hub.protects(world);
    }

    @Override
    protected Object region(World world, int x, int z) {
        return "hub";
    }

    @Override
    protected boolean mayBuild(Player player, Location at) {
        return hub.mayBuild(player);
    }

    @Override
    protected boolean mayUse(Player player, Location at) {
        return hub.mayBuild(player);
    }

    @Override
    protected boolean mayFight(Player attacker, Player victim) {
        return hub.inMatch(attacker) && hub.inMatch(victim);
    }

    @Override
    protected String refusal(Player player, Location at) {
        return player.hasPermission(HubModule.ADMIN) ? "The hub is protected. Switch to creative mode or type /hub edit to build here." : "The hub is protected.";
    }
}
