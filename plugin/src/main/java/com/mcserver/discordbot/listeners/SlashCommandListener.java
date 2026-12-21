package com.mcserver.discordbot.listeners;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.ReplyPolicy;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.commands.SlashContext;
import com.mcserver.discordbot.commands.SlashSpecs;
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

    public SlashCommandListener(Map<String, BotCommand> commands) {
        this.commands = commands;
    }

    @Override
    public void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
        BotCommand command = commands.get(event.getName());
        if (command == null || event.getGuild() == null) {
            event.reply("That command isn't available here.").setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.ERROR)).queue();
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
