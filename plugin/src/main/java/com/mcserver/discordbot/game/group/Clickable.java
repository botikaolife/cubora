package com.mcserver.discordbot.game.group;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;

/** The [Accept] and [Deny] line under a request. */
public final class Clickable {

    private Clickable() { }

    public static void answer(Player to, String acceptCommand, String denyCommand) {
        to.sendMessage(Component.text("            ").append(button("[Accept]", NamedTextColor.GREEN, acceptCommand))
                .append(Component.text("  ")).append(button("[Deny]", NamedTextColor.RED, denyCommand)));
    }

    private static Component button(String label, NamedTextColor colour, String command) {
        return Component.text(label, colour, TextDecoration.BOLD).clickEvent(ClickEvent.runCommand(command))
                .hoverEvent(HoverEvent.showText(Component.text(command)));
    }
}
