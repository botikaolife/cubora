package com.mcserver.discordbot.linking;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

/** What {@code /link} was asked to do, and the clickable join message. */
public final class LinkPrompt {

    public enum Action { START, SKIP, REDEEM }

    private LinkPrompt() { }

    /** No argument = start linking, {@code skip} = stop asking, anything else is treated as a code to redeem. */
    public static Action parse(String[] args) {
        if (args == null || args.length == 0) return Action.START;
        return args[0].trim().equalsIgnoreCase("skip") ? Action.SKIP : Action.REDEEM;
    }

    /** {@code Link your Discord?  [Link Discord] [Skip]} with click and hover events. */
    public static Component message() {
        Component link = Component.text("[Link Discord]", NamedTextColor.GREEN, TextDecoration.BOLD)
                .clickEvent(ClickEvent.runCommand("/link"))
                .hoverEvent(HoverEvent.showText(Component.text("Get a code to link your Discord account")));
        Component skip = Component.text("[Skip]", NamedTextColor.RED)
                .clickEvent(ClickEvent.runCommand("/link skip"))
                .hoverEvent(HoverEvent.showText(Component.text("Don't ask me again")));
        return Component.text("Link your Discord account? ", NamedTextColor.GRAY)
                .append(link)
                .append(Component.text(" "))
                .append(skip);
    }
}
