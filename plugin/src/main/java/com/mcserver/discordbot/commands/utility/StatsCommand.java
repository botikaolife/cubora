package com.mcserver.discordbot.commands.utility;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.linking.LinkStore;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import com.mcserver.discordbot.commands.CommandContext;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import org.bukkit.Bukkit;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Pulls every "general" (untyped) Bukkit statistic for a linked player and
 * dumps it into one embed - playtime, combat, movement, misc.
 *
 * IMPORTANT LIMITATION: Bukkit's Statistic API is only readable off a live
 * {@link Player} object, not an OfflinePlayer - the server doesn't expose a
 * public API to read another player's stats.json from disk while they're
 * offline. So this only works for players currently online on the Minecraft
 * server; offline players get a clear "come back online" message instead of
 * a wall of zeroes, same spirit as the existing in-memory-only caveats on
 * !remindme / !afk.
 */
public class StatsCommand implements BotCommand, SlashCapable {

    private final LinkStore linkStore;

    public StatsCommand(LinkStore linkStore) {
        this.linkStore = linkStore;
    }

    @Override public String getName() { return "stats"; }
    @Override public String getDescription() { return "Show a linked player's full Minecraft statistics (playtime, combat, movement, misc)"; }
    @Override public String getUsage() { return "!stats [@user | minecraft_username]"; }
    @Override public String getExample() { return "!stats Steve_Builds"; }
    @Override public String getCategory() { return "Utility"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        List<User> mentioned = event.getMentionedUsers();
        String mentionedId = mentioned.isEmpty() ? null : mentioned.get(0).getId();
        String mentionedFallbackName = mentioned.isEmpty() ? null : mentioned.get(0).getName();
        String usernameArg = mentioned.isEmpty() && args.length > 0 ? args[0] : null;

        resolve(mentionedId, mentionedFallbackName, usernameArg, event.getAuthor().getId(), event.getAuthor().getName(),
                error -> event.getChannel().sendMessage(error).queue(),
                embed -> event.getChannel().sendMessageEmbeds(embed).queue());
    }

    @Override
    public CommandData getSlashData() {
        return Commands.slash(getName(), getDescription())
                .addOptions(
                        new OptionData(OptionType.USER, "user", "Discord user to look up (defaults to you)", false),
                        new OptionData(OptionType.STRING, "username", "Minecraft username to look up", false)
                );
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Member memberOption = event.getOption("user") != null ? event.getOption("user").getAsMember() : null;
        String mentionedId = memberOption != null ? memberOption.getId() : null;
        String mentionedFallbackName = memberOption != null ? memberOption.getUser().getName() : null;
        String usernameArg = event.getOption("username") != null ? event.getOption("username").getAsString() : null;

        event.deferReply().queue();
        resolve(mentionedId, mentionedFallbackName, usernameArg, event.getUser().getId(), event.getUser().getName(),
                error -> event.getHook().sendMessage(error).queue(),
                embed -> event.getHook().sendMessageEmbeds(embed).queue());
    }

    private void resolve(String mentionedId, String mentionedFallbackName, String usernameArg,
                          String selfDiscordId, String selfName,
                          java.util.function.Consumer<String> onError, java.util.function.Consumer<MessageEmbed> onSuccess) {

        UUID uuid;
        String label;

        if (mentionedId != null) {
            uuid = linkStore.getUuidByDiscordId(mentionedId);
            label = mentionedFallbackName;
            if (uuid == null) {
                onError.accept("<@" + mentionedId + "> isn't linked to a Minecraft account.");
                return;
            }
        } else if (usernameArg != null) {
            uuid = linkStore.getUuidByUsername(usernameArg);
            label = usernameArg;
            if (uuid == null) {
                onError.accept("No known Minecraft player named `" + usernameArg + "`.");
                return;
            }
        } else {
            uuid = linkStore.getUuidByDiscordId(selfDiscordId);
            label = selfName;
            if (uuid == null) {
                onError.accept(
                        "Your Discord account isn't linked to a Minecraft account. Run `/link` in-game first, " +
                        "or use `!stats <minecraft_username>` to look someone else up."
                );
                return;
            }
        }

        Player player = Bukkit.getPlayer(uuid);
        String username = linkStore.getUsername(uuid);
        if (username != null) label = username;

        if (player == null || !player.isOnline()) {
            onError.accept(
                    "**" + label + "** needs to be online on the Minecraft server for me to read their stats " +
                    "(Bukkit only exposes live stats, not offline stat files)."
            );
            return;
        }

        onSuccess.accept(buildEmbed(player, uuid, label));
    }

    private MessageEmbed buildEmbed(Player player, UUID uuid, String label) {
        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("📊 Stats — " + label)
                .setThumbnail(com.mcserver.discordbot.linking.SkinRender.avatar(uuid, player.getName(), 128));

        long playTicks = safeStat(player, Statistic.PLAY_ONE_MINUTE);
        long hours = playTicks / 20 / 3600;
        long minutes = (playTicks / 20 / 60) % 60;

        embed.addField("⏱️ General",
                "Playtime: **" + hours + "h " + minutes + "m**\n" +
                "Time since last death: **" + ticksToDuration(safeStat(player, Statistic.TIME_SINCE_DEATH)) + "**\n" +
                "Time since last rest: **" + ticksToDuration(safeStat(player, Statistic.TIME_SINCE_REST)) + "**\n" +
                "Current XP level: **" + player.getLevel() + "**\n" +
                "Current health: **" + Math.round(player.getHealth()) + " / " + Math.round(player.getMaxHealth()) + "**",
                false);

        embed.addField("⚔️ Combat",
                "Mob kills: **" + fmt(safeStat(player, Statistic.MOB_KILLS)) + "**\n" +
                "Player kills: **" + fmt(safeStat(player, Statistic.PLAYER_KILLS)) + "**\n" +
                "Deaths: **" + fmt(safeStat(player, Statistic.DEATHS)) + "**\n" +
                "Damage dealt: **" + fmt(safeStat(player, Statistic.DAMAGE_DEALT) / 10) + "**\n" +
                "Damage taken: **" + fmt(safeStat(player, Statistic.DAMAGE_TAKEN) / 10) + "**",
                false);

        embed.addField("🏃 Movement",
                "Walked: **" + cmToBlocks(safeStat(player, Statistic.WALK_ONE_CM)) + " blocks**\n" +
                "Sprinted: **" + cmToBlocks(safeStat(player, Statistic.SPRINT_ONE_CM)) + " blocks**\n" +
                "Swam: **" + cmToBlocks(safeStat(player, Statistic.SWIM_ONE_CM)) + " blocks**\n" +
                "Flown: **" + cmToBlocks(safeStat(player, Statistic.FLY_ONE_CM)) + " blocks**\n" +
                "Fallen: **" + cmToBlocks(safeStat(player, Statistic.FALL_ONE_CM)) + " blocks**\n" +
                "Jumps: **" + fmt(safeStat(player, Statistic.JUMP)) + "**",
                false);

        embed.addField("🌾 Misc",
                "Fish caught: **" + fmt(safeStat(player, Statistic.FISH_CAUGHT)) + "**\n" +
                "Animals bred: **" + fmt(safeStat(player, Statistic.ANIMALS_BRED)) + "**\n" +
                "Times slept: **" + fmt(safeStat(player, Statistic.SLEEP_IN_BED)) + "**\n" +
                "Villager trades: **" + fmt(safeStat(player, Statistic.TRADED_WITH_VILLAGER)) + "**\n" +
                "Raids won: **" + fmt(safeStat(player, Statistic.RAID_WIN)) + "**",
                false);

        return embed.build();
    }

    /** Some statistics don't exist on every server version - never let one bad lookup kill the whole embed. */
    private long safeStat(Player player, Statistic statistic) {
        try {
            return player.getStatistic(statistic);
        } catch (Exception e) {
            return 0L;
        }
    }

    private String cmToBlocks(long cm) {
        return fmt(cm / 100);
    }

    private String ticksToDuration(long ticks) {
        long totalSeconds = ticks / 20;
        long h = totalSeconds / 3600;
        long m = (totalSeconds / 60) % 60;
        if (h > 0) return h + "h " + m + "m";
        return m + "m";
    }

    private String fmt(long value) {
        return String.format(Locale.US, "%,d", value);
    }
}
