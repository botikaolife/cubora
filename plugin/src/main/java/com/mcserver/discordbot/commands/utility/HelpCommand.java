package com.mcserver.discordbot.commands.utility;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.ModuleCommands;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import com.mcserver.discordbot.commands.CommandContext;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * `!help` (no args) always shows the full, clear reference now - every
 * command grouped by category, each with its description and a real
 * example. `!help <command>` still zooms in on one command for the "Usage"
 * line and category tag that the full list leaves out to stay readable.
 */
public class HelpCommand implements BotCommand, SlashCapable {

    private final Map<String, BotCommand> commands;
    private final String prefix;

    public HelpCommand(Map<String, BotCommand> commands, String prefix) {
        this.commands = commands;
        this.prefix = prefix;
    }

    @Override public String getName() { return "help"; }
    @Override public String getDescription() { return "Show the full command list, or details on one command"; }
    @Override public String getUsage() { return "!help [command]"; }
    @Override public String getExample() { return "!help ban"; }
    @Override public String getCategory() { return "Utility"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        String query = args.length > 0 ? args[0] : null;
        respond(query, embed -> event.getChannel().sendMessageEmbeds(embed).queue());
    }

    @Override
    public CommandData getSlashData() {
        return Commands.slash(getName(), getDescription())
                .addOptions(new OptionData(OptionType.STRING, "command", "A specific command to look up", false));
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        String query = event.getOption("command") != null ? event.getOption("command").getAsString() : null;
        event.deferReply().queue();
        respond(query, embed -> event.getHook().sendMessageEmbeds(embed).queue());
    }

    /** Both prefix and slash entry points go through here so their output stays in sync. */
    private void respond(String query, Consumer<MessageEmbed> sendEmbed) {
        if (query != null && !query.equalsIgnoreCase("all")) {
            BotCommand command = commands.get(query.toLowerCase());
            if (command == null) {
                sendEmbed.accept(EmbedUtil.base().setDescription("No command found named `" + query + "`.").build());
                return;
            }
            EmbedBuilder embed = EmbedUtil.base()
                    .setTitle("Command: " + command.getName())
                    .addField("Description", command.getDescription(), false)
                    .addField("Usage", "`" + command.getUsage() + "`", false)
                    .addField("Example", "`" + command.getExample() + "`", false)
                    .addField("Category", command.getCategory(), false);
            sendEmbed.accept(embed.build());
            return;
        }

        for (MessageEmbed embed : buildFullReference()) {
            sendEmbed.accept(embed);
        }
    }

    /**
     * One field per command (name, description, example), grouped by category. A category that is over Discord's
     * limits for one embed (25 fields, 6000 characters) goes on in the next.
     */
    List<MessageEmbed> buildFullReference() {
        Map<String, List<BotCommand>> categories = new LinkedHashMap<>();
        for (BotCommand cmd : ModuleCommands.snapshot(commands)) {
            categories.computeIfAbsent(cmd.getCategory(), k -> new ArrayList<>()).add(cmd);
        }

        List<MessageEmbed> embeds = new ArrayList<>();
        for (Map.Entry<String, List<BotCommand>> entry : categories.entrySet()) {
            String title = "📖 " + entry.getKey() + " Commands";
            EmbedBuilder embed = EmbedUtil.base().setTitle(title);
            for (BotCommand cmd : entry.getValue()) {
                MessageEmbed.Field field = new MessageEmbed.Field(prefix + cmd.getName(),
                        cmd.getDescription() + "\n**Example:** `" + cmd.getExample() + "`", false);
                if (embed.getFields().size() == MessageEmbed.MAX_FIELD_AMOUNT
                        || embed.length() + field.getName().length() + field.getValue().length() > MessageEmbed.EMBED_MAX_LENGTH_BOT) {
                    embeds.add(embed.build());
                    embed = EmbedUtil.base().setTitle(title + " (continued)");
                }
                embed.addField(field);
            }
            embeds.add(embed.build());
        }
        return embeds;
    }
}
