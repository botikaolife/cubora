package com.mcserver.discordbot.commands.utility;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import net.dv8tion.jda.api.entities.MessageEmbed;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HelpCommandTest {

    private static BotCommand command(String name, String description) {
        return new BotCommand() {
            @Override public String getName() { return name; }
            @Override public String getDescription() { return description; }
            @Override public String getUsage() { return name; }
            @Override public String getExample() { return name; }
            @Override public String getCategory() { return "Moderation"; }
            @Override public void execute(CommandContext event, String[] args) { }
        };
    }

    private static List<MessageEmbed> help(int count, String description) {
        Map<String, BotCommand> commands = Collections.synchronizedMap(new LinkedHashMap<>());
        for (int i = 0; i < count; i++) commands.put("c" + i, command("c" + i, description));
        return new HelpCommand(commands, "/").buildFullReference();
    }

    @Test
    void aCategoryOverTheFieldLimitGoesOnInTheNextEmbed() {
        List<MessageEmbed> embeds = help(60, "Does something");
        assertEquals(3, embeds.size());
        assertEquals(60, embeds.stream().mapToInt(e -> e.getFields().size()).sum());
    }

    @Test
    void longDescriptionsStayUnderTheSizeLimit() {
        List<MessageEmbed> embeds = help(20, "x".repeat(900));
        assertEquals(20, embeds.stream().mapToInt(e -> e.getFields().size()).sum());
        for (MessageEmbed embed : embeds) assertTrue(embed.getLength() <= MessageEmbed.EMBED_MAX_LENGTH_BOT);
    }
}
