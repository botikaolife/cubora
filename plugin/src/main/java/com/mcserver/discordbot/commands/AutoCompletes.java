package com.mcserver.discordbot.commands;

import net.dv8tion.jda.api.events.interaction.command.CommandAutoCompleteInteractionEvent;

/** A slash command that suggests values while someone types, for options with more than Discord's 25 fixed choices. */
public interface AutoCompletes {

    void complete(CommandAutoCompleteInteractionEvent event);
}
