package com.mcserver.discordbot.setup;

import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.SettingsStore;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.guild.GuildJoinEvent;
import net.dv8tion.jda.api.events.guild.GuildReadyEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;

import java.util.function.Consumer;

/**
 * The first-run message: when the bot is in a server that has never been set up, the owner gets one DM
 * pointing at {@code /setup}. If DMs are closed, the server's system channel gets a short note instead.
 * Sent once per server (remembered in the database), never repeated.
 *
 * Servers the bot was already in that have settings stored (configured by hand before /setup existed)
 * are left alone and never DMed.
 */
public class FirstRunListener extends ListenerAdapter {

    private final SettingsStore settings;
    private final SetupService setup;
    private final Consumer<String> warn;

    public FirstRunListener(SettingsStore settings, SetupService setup, Consumer<String> warn) {
        this.settings = settings;
        this.setup = setup;
        this.warn = warn;
    }

    @Override
    public void onGuildJoin(GuildJoinEvent event) {
        maybeWelcome(event.getGuild(), true);
    }

    @Override
    public void onGuildReady(GuildReadyEvent event) {
        maybeWelcome(event.getGuild(), false);
    }

    private void maybeWelcome(Guild guild, boolean justJoined) {
        try {
            String id = guild.getId();
            if (setup.isConfigured(id) || settings.get(id, SetupService.DM_SENT_KEY) != null) return;
            if (!justJoined && settings.hasAny(id)) return; // set up by hand earlier: don't nag
            settings.set(id, SetupService.DM_SENT_KEY, "pending");

            MessageEmbed embed = EmbedUtil.base()
                    .setTitle("👋 Thanks for adding Minecord to " + guild.getName())
                    .setDescription("Run **/setup** in your server and I can build it for you: roles, categories and channels,"
                            + " the Minecraft chat bridge, welcome messages, autorole, logs and tickets. You see a preview first,"
                            + " and nothing existing is ever deleted or renamed.\n\n"
                            + "Before you start, make sure my role has **Manage Roles** and **Manage Channels** (not Administrator).")
                    .build();
            guild.retrieveOwner().queue(
                    owner -> owner.getUser().openPrivateChannel().queue(
                            dm -> dm.sendMessageEmbeds(embed).queue(
                                    ok -> settings.set(id, SetupService.DM_SENT_KEY, "dm"),
                                    err -> fallback(guild, embed)),
                            err -> fallback(guild, embed)),
                    err -> fallback(guild, embed));
        } catch (RuntimeException e) {
            warn.accept("First-run message failed for " + guild.getName() + ": " + e.getMessage());
        }
    }

    private void fallback(Guild guild, MessageEmbed embed) {
        TextChannel channel = guild.getSystemChannel();
        if (channel != null && channel.canTalk()) {
            channel.sendMessageEmbeds(embed).queue(ok -> settings.set(guild.getId(), SetupService.DM_SENT_KEY, "channel"), err -> { });
        }
    }
}
