package com.mcserver.discordbot.util;

import net.dv8tion.jda.api.EmbedBuilder;

import java.awt.Color;
import java.time.Instant;

public class EmbedUtil {

    public static final Color BLUE = new Color(0x34, 0x98, 0xdb);

    // Every embed in the bot should be built from this so they all stay blue.
    public static EmbedBuilder base() {
        return new EmbedBuilder().setColor(BLUE).setTimestamp(Instant.now());
    }
}
