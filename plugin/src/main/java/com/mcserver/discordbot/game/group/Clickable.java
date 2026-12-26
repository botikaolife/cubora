package com.mcserver.discordbot.game.group;

import com.mcserver.discordbot.game.util.Msg;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;

import java.util.function.Predicate;

/** The [Accept] and [Deny] line under a request. */
public final class Clickable {

    private static volatile Predicate<Player> typing = player -> false;

    private Clickable() { }

    /** Who can't click in chat and gets the command to type instead. */
    public static void typing(Predicate<Player> who) {
        typing = who;
    }

    public static boolean mustType(Player player) {
        return typing.test(player);
    }

    public static void answer(Player to, String acceptCommand, String denyCommand) {
        if (mustType(to)) {
            Msg.info(to, "Type " + acceptCommand + " or " + denyCommand + ".");
            return;
        }
        to.sendMessage(Component.text("            ").append(button(Msg.tr(to, "[Accept]"), NamedTextColor.GREEN, acceptCommand))
                .append(Component.text("  ")).append(button(Msg.tr(to, "[Deny]"), NamedTextColor.RED, denyCommand)));
    }

    /** A line that puts the start of a command into the chat box, for the player to finish. */
    public static void finish(Player to, String text, String command) {
        if (mustType(to)) {
            Msg.info(to, Msg.tr(to, text) + " " + command.strip() + " ...");
            return;
        }
        to.sendMessage(Component.text("» " + Msg.tr(to, text), NamedTextColor.AQUA).clickEvent(ClickEvent.suggestCommand(command))
                .hoverEvent(HoverEvent.showText(Component.text(Msg.tr(to, "Click, then finish the line: " + command)))));
    }

    /** A sentence with a button that runs a command after it. */
    public static void button(Player to, String text, String label, String command) {
        if (mustType(to)) Msg.info(to, text + " " + command);
        else to.sendMessage(button(Msg.tr(to, label), NamedTextColor.GREEN, command).append(Component.text(" " + Msg.tr(to, text), NamedTextColor.GRAY).decoration(TextDecoration.BOLD, false)));
    }

    private static Component button(String label, NamedTextColor colour, String command) {
        return Component.text(label, colour, TextDecoration.BOLD).clickEvent(ClickEvent.runCommand(command))
                .hoverEvent(HoverEvent.showText(Component.text(command)));
    }
}
