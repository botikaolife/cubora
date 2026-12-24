package com.mcserver.discordbot.game.worlds;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * Writes behind every name in the player list where that player is. Nicknames and Discord ranks write there too, so
 * whatever else is found there counts as the name and stays in front. Main thread.
 */
final class ModeTags {

    private record Shown(Component name, Component whole) { }

    private final Map<UUID, Shown> shown = new HashMap<>();

    /** @param where what to write, or null for nothing */
    void show(Function<Player, String> where) {
        shown.keySet().removeIf(u -> Bukkit.getPlayer(u) == null);
        for (Player p : Bukkit.getOnlinePlayers()) {
            Shown before = shown.get(p.getUniqueId());
            Component now = p.playerListName();
            Component name = before != null && before.whole().equals(now) ? before.name() : now;
            String text = where.apply(p);
            if (text == null) {
                if (before != null && before.whole().equals(now)) p.playerListName(name);
                shown.remove(p.getUniqueId());
                continue;
            }
            Component whole = Component.empty().append(name).append(Component.text(" " + text, NamedTextColor.DARK_GRAY));
            if (!whole.equals(now)) p.playerListName(whole);
            shown.put(p.getUniqueId(), new Shown(name, p.playerListName()));
        }
    }
}
