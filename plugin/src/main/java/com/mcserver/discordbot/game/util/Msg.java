package com.mcserver.discordbot.game.util;

import org.bukkit.command.CommandSender;

/** Chat output in one consistent style. */
public final class Msg {

    private static final String PREFIX = "§8[§bMinecord§8] ";

    private Msg() { }

    public static void ok(CommandSender to, String text) {
        to.sendMessage(PREFIX + "§a" + text);
    }

    public static void info(CommandSender to, String text) {
        to.sendMessage(PREFIX + "§7" + text);
    }

    public static void err(CommandSender to, String text) {
        to.sendMessage(PREFIX + "§c" + text);
    }

    public static void raw(CommandSender to, String text) {
        to.sendMessage(text);
    }
}
