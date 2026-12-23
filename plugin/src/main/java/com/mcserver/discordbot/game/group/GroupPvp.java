package com.mcserver.discordbot.game.group;

import com.mcserver.discordbot.pvp.PvpShield;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.function.BiPredicate;

/** Members of the same party or clan cannot hurt each other while friendly fire is off. */
public final class GroupPvp extends PvpShield {

    private final BiPredicate<Player, Player> together;
    private final String kind;

    public GroupPvp(String kind, BiPredicate<Player, Player> together) {
        this.kind = kind;
        this.together = together;
    }

    @Override
    protected boolean blocks(Player attacker, Player victim) {
        return together.test(attacker, victim);
    }

    @Override
    protected void warn(Player attacker, Player victim) {
        attacker.sendActionBar(Component.text(victim.getName() + " is in your " + kind + ".", NamedTextColor.RED));
    }
}
