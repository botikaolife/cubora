package com.mcserver.discordbot.commands.leveling;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.LevelingStore;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import com.mcserver.discordbot.commands.CommandContext;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;

import java.util.List;
import java.util.Map;

public class LeaderboardCommand implements BotCommand, SlashCapable {

    private static final String[] MEDALS = { "🥇", "🥈", "🥉" };

    private final LevelingStore levelingStore;

    public LeaderboardCommand(LevelingStore levelingStore) {
        this.levelingStore = levelingStore;
    }

    @Override public String getName() { return "leaderboard"; }
    @Override public String getDescription() { return "Show the top 10 chat-XP earners in this server"; }
    @Override public String getUsage() { return "!leaderboard"; }
    @Override public String getExample() { return "!leaderboard"; }
    @Override public String getCategory() { return "Leveling"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        event.getChannel().sendMessageEmbeds(buildEmbed(event.getGuild().getId())).queue();
    }

    @Override
    public CommandData getSlashData() {
        return Commands.slash(getName(), getDescription());
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        event.replyEmbeds(buildEmbed(event.getGuild().getId())).queue();
    }

    private MessageEmbed buildEmbed(String guildId) {
        List<Map.Entry<String, Long>> top = levelingStore.getLeaderboard(guildId, 10);

        EmbedBuilder embed = EmbedUtil.base().setTitle("📈 Chat Leaderboard");

        if (top.isEmpty()) {
            embed.setDescription("Nobody's earned any chat XP yet.");
            return embed.build();
        }

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < top.size(); i++) {
            Map.Entry<String, Long> entry = top.get(i);
            String prefix = i < MEDALS.length ? MEDALS[i] : (i + 1) + ".";
            int level = LevelingStore.levelFromXp(entry.getValue());
            sb.append(prefix).append(" <@").append(entry.getKey()).append("> — Level ")
                    .append(level).append(" (").append(String.format("%,d", entry.getValue())).append(" XP)\n");
        }
        embed.setDescription(sb.toString());
        return embed.build();
    }
}
