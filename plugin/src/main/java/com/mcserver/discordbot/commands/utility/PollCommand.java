package com.mcserver.discordbot.commands.utility;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.ArgsUtil;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import com.mcserver.discordbot.commands.CommandContext;

import java.util.Arrays;
import java.util.List;

public class PollCommand implements BotCommand {

    private static final String[] NUMBER_EMOJI = { "1️⃣", "2️⃣", "3️⃣", "4️⃣", "5️⃣", "6️⃣", "7️⃣", "8️⃣", "9️⃣" };

    @Override public String getName() { return "poll"; }
    @Override public String getDescription() { return "Start a reaction poll. Separate multiple options with `|`"; }
    @Override public String getUsage() { return "!poll <question> | <option1> | <option2> ..."; }
    @Override public String getExample() { return "!poll Best biome? | Plains | Desert | Taiga"; }
    @Override public String getCategory() { return "Utility"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        String raw = ArgsUtil.joinFrom(args, 0);
        if (raw.isBlank()) {
            event.replyPrivate("Please provide a question, e.g. `!poll Should we wipe the map?`");
            return;
        }

        List<String> parts = Arrays.stream(raw.split("\\|")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        String question = parts.get(0);
        List<String> options = parts.subList(1, parts.size());

        if (options.size() > NUMBER_EMOJI.length) {
            event.replyPrivate("Please provide at most " + NUMBER_EMOJI.length + " options.");
            return;
        }

        EmbedBuilder embed = EmbedUtil.base().setTitle("📊 " + question);

        if (options.isEmpty()) {
            // Simple yes/no poll.
            embed.setDescription("React below to vote!");
            event.getChannel().sendMessageEmbeds(embed.build()).queue(message -> {
                message.addReaction(Emoji.fromUnicode("👍")).queue();
                message.addReaction(Emoji.fromUnicode("👎")).queue();
            });
            return;
        }

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < options.size(); i++) {
            sb.append(NUMBER_EMOJI[i]).append(" ").append(options.get(i)).append("\n");
        }
        embed.setDescription(sb.toString());

        event.getChannel().sendMessageEmbeds(embed.build()).queue(message -> {
            for (int i = 0; i < options.size(); i++) {
                message.addReaction(Emoji.fromUnicode(NUMBER_EMOJI[i])).queue();
            }
        });
    }
}
