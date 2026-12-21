package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.commands.SlashCapable;

/** A slash-only command: the prefix form points at the slash form. */
interface CrossCommand extends BotCommand, SlashCapable {

    @Override
    default String getCategory() {
        return "Community";
    }

    @Override
    default void execute(CommandContext event, String[] args) {
        event.replyPrivate("Please use the slash command: " + getUsage());
    }
}
