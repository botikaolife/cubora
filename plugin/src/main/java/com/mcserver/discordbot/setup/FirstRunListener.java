package com.mcserver.discordbot.setup;

import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.SettingsStore;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.guild.GuildJoinEvent;
import net.dv8tion.jda.api.events.guild.GuildReadyEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;

import java.util.function.Consumer;

/**
 * What happens when the bot meets a server that has never been set up. An empty new server is built at once, with
 * the usual answers for a few friends, and a message there says how to change it. On any other server nothing is
 * touched: the owner gets one DM pointing at {@code /setup}, or, if DMs are closed, the system channel gets it.
 * Both happen once per server (remembered in the database).
 *
 * Servers the bot was already in that have settings stored (configured by hand before /setup existed)
 * are left alone and never DMed.
 */
public class FirstRunListener extends ListenerAdapter {

    private final SettingsStore settings;
    private final SetupService setup;
    private final SetupRunner runner;
    private final boolean buildEmpty;
    private final boolean message;
    private final Consumer<String> warn;

    /**
     * @param buildEmpty build an empty new server without asking ({@code setup.auto-build})
     * @param message    tell the owner about {@code /setup} ({@code setup.first-run-dm})
     */
    public FirstRunListener(SettingsStore settings, SetupRunner runner, boolean buildEmpty, boolean message, Consumer<String> warn) {
        this.settings = settings;
        this.setup = runner.service();
        this.runner = runner;
        this.buildEmpty = buildEmpty;
        this.message = message;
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
            if (buildEmpty && buildNow(guild)) {
                settings.set(id, SetupService.DM_SENT_KEY, "built");
                return;
            }
            if (!message) return;
            settings.set(id, SetupService.DM_SENT_KEY, "pending");

            MessageEmbed embed = EmbedUtil.base()
                    .setTitle("👋 Thanks for adding Cubora to " + guild.getName())
                    .setDescription("Run **/setup** in your server. I ask four short questions, show you what I would build,"
                            + " and make it when you say so. Nothing you already have is deleted.\n\n"
                            + "The easiest way is to give my role **Administrator**, which the invite link asks for.")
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

    /** Builds the server if it is still as Discord made it and the bot may do so. @return true if the build started */
    private boolean buildNow(Guild guild) {
        SetupRunner.Order order = new SetupRunner.Order(SetupChoices.usual(Blueprint.Audience.FRIENDS, Blueprint.Size.SMALL), null, false);
        SetupRunner.Draft draft = runner.draft(guild, order);
        if (!draft.untouched() || !draft.ready()) return false;
        return runner.start(guild, order, guild.getSelfMember().getId(), progress -> { }, (summary, result) -> announce(guild, summary, result));
    }

    private void announce(Guild guild, MessageEmbed summary, ServerBuilder.Result result) {
        String chat = result == null ? null : result.ids().get(Blueprint.CHAT);
        TextChannel channel = chat == null ? guild.getSystemChannel() : guild.getTextChannelById(chat);
        if (channel == null || !channel.canTalk()) return;
        MessageEmbed embed = result == null || !result.clean() ? summary : EmbedUtil.base().setTimestamp(null)
                .setTitle("✨ Your server is ready")
                .setDescription("I made the channels, roles and voice rooms for you and your friends. In this channel you also talk"
                        + " with everyone who is in the Minecraft server.\n\nWant another theme, more channels or other names? Press the button.")
                .build();
        channel.sendMessage("<@" + guild.getOwnerId() + ">").addEmbeds(embed)
                .setComponents(ActionRow.of(Button.primary(SetupScreens.OPEN, "Change it"))).queue(ok -> { }, err -> { });
    }

    private void fallback(Guild guild, MessageEmbed embed) {
        TextChannel channel = guild.getSystemChannel();
        if (channel != null && channel.canTalk()) {
            channel.sendMessageEmbeds(embed).queue(ok -> settings.set(guild.getId(), SetupService.DM_SENT_KEY, "channel"), err -> { });
        }
    }
}
