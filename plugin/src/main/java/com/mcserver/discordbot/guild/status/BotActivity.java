package com.mcserver.discordbot.guild.status;

import com.mcserver.discordbot.settings.ModuleLifecycle;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Activity;

import java.util.function.Supplier;

/** The "Playing ..." line under the bot's name. {@code {players}} and {@code {max}} are the numbers of the Minecraft server. */
public final class BotActivity implements ModuleLifecycle {

    private final Supplier<JDA> jda;
    private final Supplier<String> text;
    private final Supplier<StatusBoardCommand.Minecraft> minecraft;

    public BotActivity(Supplier<JDA> jda, Supplier<String> text, Supplier<StatusBoardCommand.Minecraft> minecraft) {
        this.jda = jda;
        this.text = text;
        this.minecraft = minecraft;
    }

    @Override public void enable() { }

    @Override
    public void disable() {
        JDA bot = jda.get();
        if (bot != null) bot.getPresence().setActivity(null);
    }

    /** Timer thread. Tells Discord only when the line has changed. */
    public void tick() {
        JDA bot = jda.get();
        if (bot == null || bot.getStatus() != JDA.Status.CONNECTED) return;
        String line = line(text.get(), text.get().contains("{") ? minecraft.get() : null);
        Activity now = bot.getPresence().getActivity();
        if (line.equals(now == null ? "" : now.getName())) return;
        bot.getPresence().setActivity(line.isEmpty() ? null : Activity.playing(line));
    }

    static String line(String text, StatusBoardCommand.Minecraft mc) {
        String line = text.replace("{players}", mc == null ? "?" : String.valueOf(mc.online())).replace("{max}", mc == null ? "?" : String.valueOf(mc.max())).strip();
        return line.length() > Activity.MAX_ACTIVITY_NAME_LENGTH ? line.substring(0, Activity.MAX_ACTIVITY_NAME_LENGTH) : line;
    }
}
