package com.mcserver.discordbot.commands.utility;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.ArgsUtil;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.ReminderManager;
import net.dv8tion.jda.api.EmbedBuilder;
import com.mcserver.discordbot.commands.CommandContext;

import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class RemindMeCommand implements BotCommand {

    // Matches things like "10m", "2h", "1d", "45s"
    private static final Pattern DURATION_PATTERN = Pattern.compile("^(\\d+)([smhd])$", Pattern.CASE_INSENSITIVE);
    private static final Duration MAX_DELAY = Duration.ofDays(30);

    private final ReminderManager reminderManager;

    public RemindMeCommand(ReminderManager reminderManager) {
        this.reminderManager = reminderManager;
    }

    @Override public String getName() { return "remindme"; }
    @Override public String getDescription() { return "Get pinged with a reminder later (lost on server restart)"; }
    @Override public String getUsage() { return "!remindme <10m|2h|1d> <message>"; }
    @Override public String getExample() { return "!remindme 2h Restock the shop"; }
    @Override public String getCategory() { return "Utility"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        if (args.length < 2) {
            event.replyPrivate("Usage: `!remindme 30m check the auction house`");
            return;
        }

        Matcher matcher = DURATION_PATTERN.matcher(args[0]);
        if (!matcher.matches()) {
            event.replyPrivate("Please give a duration like `10m`, `2h`, or `1d`.");
            return;
        }

        long amount = Long.parseLong(matcher.group(1));
        Duration delay = switch (matcher.group(2).toLowerCase()) {
            case "s" -> Duration.ofSeconds(amount);
            case "m" -> Duration.ofMinutes(amount);
            case "h" -> Duration.ofHours(amount);
            case "d" -> Duration.ofDays(amount);
            default -> Duration.ZERO;
        };

        if (delay.isZero() || delay.isNegative()) {
            event.replyPrivate("Please give a duration greater than 0.");
            return;
        }
        if (delay.compareTo(MAX_DELAY) > 0) {
            event.replyPrivate("Reminders can be at most 30 days out.");
            return;
        }

        String reminderText = ArgsUtil.joinFrom(args, 1);
        reminderManager.schedule(event.getChannel(), event.getAuthor().getId(), reminderText, delay);

        EmbedBuilder embed = EmbedUtil.base().setDescription("⏰ Got it — I'll remind you in " + args[0] + ".");
        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }
}
