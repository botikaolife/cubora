package com.mcserver.discordbot.listeners;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.commands.SlashSpecs;
import com.mcserver.discordbot.commands.ModuleCommands;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.events.guild.GuildJoinEvent;
import net.dv8tion.jda.api.events.session.ReadyEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Logger;

/**
 * Registers slash commands per-guild (not globally): once when the bot logs
 * in and again whenever it joins a new server. Per-guild registration updates
 * instantly; global commands can take up to an hour to propagate.
 *
 * Only commands that are actually registered (i.e. not listed in
 * {@code disabled-commands}) are sent to Discord.
 */
public class SlashCommandRegistrationListener extends ListenerAdapter {

    /** Discord allows at most 100 slash commands per guild. */
    private static final int MAX_COMMANDS = 100;

    private final Map<String, BotCommand> commands;
    private final Logger log;
    /** False for a command whose module is switched off in that server: it is left out of that server's set. */
    private volatile java.util.function.BiPredicate<String, String> allowed = (guildId, command) -> true;

    public void setFilter(java.util.function.BiPredicate<String, String> filter) {
        this.allowed = filter == null ? (guildId, command) -> true : filter;
    }

    public SlashCommandRegistrationListener(Map<String, BotCommand> commands, Logger log) {
        this.commands = commands;
        this.log = log;
    }

    @Override
    public void onReady(ReadyEvent event) {
        syncAll(event.getJDA());
    }

    /**
     * Registers the current command set in every server the bot is in. Discord replaces the whole set, so a command
     * whose module was switched off disappears and one that was switched back on returns. Safe to call from any thread.
     */
    public void syncAll(JDA jda) {
        try {
            List<CommandData> data = buildCommandData(commands, log::warning);
            List<Guild> guilds = jda.getGuilds();
            log.info("Bot is in " + guilds.size() + " server(s); registering " + data.size() + " slash commands.");
            if (guilds.isEmpty()) {
                log.warning("The bot is not in any server. Invite it with the 'bot' and 'applications.commands' scopes.");
            }
            for (Guild guild : guilds) {
                register(guild, data);
            }
        } catch (Exception e) {
            log.log(java.util.logging.Level.SEVERE, "Slash command registration crashed", e);
        }
    }

    @Override
    public void onGuildJoin(GuildJoinEvent event) {
        try {
            register(event.getGuild(), buildCommandData(commands, log::warning));
        } catch (Exception e) {
            log.log(java.util.logging.Level.SEVERE, "Slash command registration crashed", e);
        }
    }

    /** Public and static so the mapping can be unit tested without a Discord connection. */
    public static List<CommandData> buildCommandData(Map<String, BotCommand> commands) {
        return buildCommandData(commands, message -> System.err.println("[Minecord] " + message));
    }

    /** As above, with every problem (a missing spec, a description that had to be cut) sent to {@code warn}. */
    public static List<CommandData> buildCommandData(Map<String, BotCommand> commands, Consumer<String> warn) {
        List<CommandData> data = new ArrayList<>();
        for (BotCommand command : ModuleCommands.snapshot(commands)) {
            if (data.size() >= MAX_COMMANDS) {
                warn.accept("More than " + MAX_COMMANDS + " commands - the rest are prefix-only.");
                break;
            }
            if (command instanceof SlashCapable slashCommand) {
                data.add(slashCommand.getSlashData());
                continue;
            }
            SlashSpecs.Spec spec = SlashSpecs.get(command.getName());
            if (spec == null) {
                warn.accept("No slash spec for /" + command.getName() + " - it stays prefix-only.");
                continue;
            }
            data.add(SlashSpecs.toCommandData(command, spec, warn));
        }
        return data;
    }

    private void register(Guild guild, List<CommandData> all) {
        List<CommandData> data = all.stream().filter(d -> allowed.test(guild.getId(), d.getName())).toList();
        guild.updateCommands().addCommands(data).queue(
                success -> log.info("Registered " + success.size() + " slash commands in '" + guild.getName() + "'."),
                error -> log.severe("Failed to register slash commands in '" + guild.getName() + "' ("
                        + guild.getId() + "): " + error.getMessage()
                        + " - if this says Missing Access, re-invite the bot with the applications.commands scope."));
    }
}
