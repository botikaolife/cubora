package com.mcserver.discordbot.commands.fun;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.ArgsUtil;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import com.mcserver.discordbot.commands.CommandContext;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class EightBallCommand implements BotCommand {

    private static final List<String> RESPONSES = List.of(
            "It is certain.", "Without a doubt.", "Yes, definitely.", "You may rely on it.",
            "As I see it, yes.", "Most likely.", "Outlook good.", "Signs point to yes.",
            "Reply hazy, try again.", "Ask again later.", "Better not tell you now.",
            "Cannot predict now.", "Don't count on it.", "My reply is no.",
            "My sources say no.", "Outlook not so good.", "Very doubtful."
    );

    @Override public String getName() { return "8ball"; }
    @Override public String getDescription() { return "Ask the magic 8-ball a question"; }
    @Override public String getUsage() { return "!8ball <question>"; }
    @Override public String getExample() { return "!8ball Will it rain tomorrow?"; }
    @Override public String getCategory() { return "Fun"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        if (args.length == 0) {
            event.replyPrivate("You need to ask a question!");
            return;
        }

        String answer = RESPONSES.get(ThreadLocalRandom.current().nextInt(RESPONSES.size()));
        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("🎱 Magic 8-Ball")
                .addField("Question", ArgsUtil.joinFrom(args, 0), false)
                .addField("Answer", answer, false);
        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }
}
