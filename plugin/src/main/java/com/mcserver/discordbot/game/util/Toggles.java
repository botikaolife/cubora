package com.mcserver.discordbot.game.util;

import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.command.CommandSender;

/** Checks a sub-feature switch (an on/off setting inside a module) and explains a refusal the same way everywhere. */
public final class Toggles {

    private static final String MANAGE = "minecord.settings";

    private Toggles() { }

    /** True when {@code key} is on; otherwise tells {@code sender} that {@code what} is off (and how to turn it on, for managers). */
    public static boolean on(SettingsService settings, CommandSender sender, String key, String what) {
        if (settings.getBoolean(key)) return true;
        Msg.err(sender, refusal(what, key, sender.hasPermission(MANAGE)));
        return false;
    }

    /** The refusal text, without colour. Pure. */
    public static String refusal(String what, String key, boolean canManage) {
        return what + " is turned off on this server." + (canManage ? " Turn it on with /settings set " + key + " on." : "");
    }
}
