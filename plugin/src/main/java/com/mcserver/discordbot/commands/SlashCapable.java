package com.mcserver.discordbot.commands;

import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;

/**
 * Optional add-on for a {@link BotCommand} that also wants a native
 * `/slash` version, alongside its `!prefix` version.
 *
 * Not every command implements this yet - `!prefix` commands work exactly
 * as before regardless. This is applied to the highest-traffic and newest
 * commands first (help, stats, rank, leaderboard, ticket, ping); the rest
 * can be migrated the same way over time without touching anything else.
 */
public interface SlashCapable {

    /** The slash command definition (name, description, options/subcommands) registered per-guild on startup. */
    CommandData getSlashData();

    /** Handles the interaction. Mirrors execute(), just against a SlashCommandInteractionEvent instead of a {@link CommandContext}. */
    void executeSlash(SlashCommandInteractionEvent event);
}
