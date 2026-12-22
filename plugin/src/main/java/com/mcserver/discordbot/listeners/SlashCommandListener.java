package com.mcserver.discordbot.listeners;

import com.mcserver.discordbot.commands.AutoCompletes;
import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.ReplyPolicy;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.commands.SlashContext;
import com.mcserver.discordbot.commands.SlashSpecs;
import net.dv8tion.jda.api.events.interaction.command.CommandAutoCompleteInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;

import java.util.Map;

/**
 * Routes {@code /slash} interactions. Natively slash-capable commands handle
 * their own interaction; every other command runs through a
 * {@link SlashContext} built from its {@link SlashSpecs} entry, so the same
 * command body serves both {@code !name} and {@code /name}.
 */
public class SlashCommandListener extends ListenerAdapter {

    private static final String GENERIC_ERROR = "Something went wrong running that command.";

    private final Map<String, BotCommand> commands;
    /** False for a command whose module is switched off in that server; such commands are not registered there. */
    private final java.util.function.BiPredicate<String, String> allowed;

    public SlashCommandListener(Map<String, BotCommand> commands) {
        this(commands, (guildId, command) -> true);
    }

    public SlashCommandListener(Map<String, BotCommand> commands, java.util.function.BiPredicate<String, String> allowed) {
        this.commands = commands;
        this.allowed = allowed;
    }

    @Override
    public void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
        BotCommand command = commands.get(event.getName());
        if (command == null || event.getGuild() == null) {
            event.reply("That command isn't available here.").setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.ERROR)).queue();
            return;
        }

        if (!allowed.test(event.getGuild().getId(), command.getName())) {
            // A stale command left over from before its module was switched off in this server.
            event.reply("That feature is switched off in this server.").setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.ERROR)).queue();
            return;
        }

        if (command instanceof SlashCapable slashCommand) {
            runNative(slashCommand, event);
            return;
        }

        SlashSpecs.Spec spec = SlashSpecs.get(event.getName());
        if (spec == null) {
            event.reply("That command isn't available as a slash command.").setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.ERROR)).queue();
            return;
        }

        event.deferReply(ReplyPolicy.isPrivate(ReplyPolicy.Surface.COMMAND_PLACEHOLDER)).queue();
        SlashContext context = SlashContext.from(event, spec);
        try {
            command.execute(context, context.getArgs());
            context.finish();
        } catch (Exception e) {
            context.fail(GENERIC_ERROR);
            e.printStackTrace();
        }
    }

    @Override
    public void onCommandAutoCompleteInteraction(CommandAutoCompleteInteractionEvent event) {
        if (event.getGuild() == null || !allowed.test(event.getGuild().getId(), event.getName())) return;
        if (commands.get(event.getName()) instanceof AutoCompletes command) command.complete(event);
    }

    private void runNative(SlashCapable slashCommand, SlashCommandInteractionEvent event) {
        try {
            slashCommand.executeSlash(event);
        } catch (Exception e) {
            if (event.isAcknowledged()) {
                event.getHook().sendMessage(GENERIC_ERROR).queue();
            } else {
                event.reply(GENERIC_ERROR).setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.ERROR)).queue();
            }
            e.printStackTrace();
        }
    }
}
