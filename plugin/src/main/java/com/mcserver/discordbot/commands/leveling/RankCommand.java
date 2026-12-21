package com.mcserver.discordbot.commands.leveling;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.linking.LinkStore;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.LevelingStore;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import com.mcserver.discordbot.commands.CommandContext;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;

public class RankCommand implements BotCommand, SlashCapable {

    private final LevelingStore levelingStore;
    private final LinkStore linkStore;

    public RankCommand(LevelingStore levelingStore, LinkStore linkStore) {
        this.levelingStore = levelingStore;
        this.linkStore = linkStore;
    }

    @Override public String getName() { return "rank"; }
    @Override public String getDescription() { return "Show a member's chat level and XP progress"; }
    @Override public String getUsage() { return "!rank [@user]"; }
    @Override public String getExample() { return "!rank @Steve"; }
    @Override public String getCategory() { return "Leveling"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        User target = event.getMentionedUsers().stream().findFirst().orElse(event.getAuthor());
        event.getChannel().sendMessageEmbeds(buildEmbed(event.getGuild().getId(), target)).queue();
    }

    @Override
    public CommandData getSlashData() {
        return Commands.slash(getName(), getDescription())
                .addOptions(new OptionData(OptionType.USER, "user", "Whose rank to show (defaults to you)", false));
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Member memberOption = event.getOption("user") != null ? event.getOption("user").getAsMember() : null;
        User target = memberOption != null ? memberOption.getUser() : event.getUser();
        event.replyEmbeds(buildEmbed(event.getGuild().getId(), target)).queue();
    }

    private net.dv8tion.jda.api.entities.MessageEmbed buildEmbed(String guildId, User target) {
        long xp = levelingStore.getXp(guildId, target.getId());
        int level = LevelingStore.levelFromXp(xp);
        long floor = LevelingStore.totalXpForLevel(level);
        long ceiling = LevelingStore.totalXpForLevel(level + 1);
        long into = xp - floor;
        long needed = ceiling - floor;

        int barLength = 20;
        int filled = needed <= 0 ? barLength : (int) Math.round(barLength * (into / (double) needed));
        String bar = "█".repeat(Math.max(0, Math.min(barLength, filled))) + "░".repeat(Math.max(0, barLength - filled));

        String minecraftName = linkStore.getMinecraftNameByDiscordId(target.getId());
        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("🏅 Rank — " + (minecraftName != null ? minecraftName : target.getName()))
                .setThumbnail(target.getEffectiveAvatarUrl())
                .addField("Level", String.valueOf(level), true)
                .addField("Total XP", String.format("%,d", xp), true)
                .addField("Progress", bar + "\n" + into + " / " + needed + " XP to level " + (level + 1), false);
        return embed.build();
    }
}
