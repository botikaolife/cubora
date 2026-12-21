package com.mcserver.discordbot.commands;

public interface BotCommand {
    String getName();
    String getDescription();
    String getUsage();
    String getCategory();

    /**
     * A single concrete, realistic invocation (real names/values, not
     * placeholders) shown in `!help <command>` and `!help all` next to the
     * description. Defaults to the raw usage string for any command that
     * doesn't override it, so adding a new command never breaks help output.
     */
    default String getExample() {
        return getUsage();
    }

    /**
     * Runs the command. {@code event} is either a prefix message or a slash
     * interaction - see {@link CommandContext}. {@code args} is the
     * whitespace-split argument list (for slash commands it is built from the
     * options declared in {@link SlashSpecs}).
     */
    void execute(CommandContext event, String[] args);
}
