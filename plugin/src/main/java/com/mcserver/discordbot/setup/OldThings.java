package com.mcserver.discordbot.setup;

import com.mcserver.discordbot.support.TicketRules;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * What a Discord server has that is no part of the plan: the old channels, categories and roles an admin may want to
 * get rid of. Nothing here deletes; {@link ServerBuilder#clean} does, and only what an admin saw in a list and agreed to.
 */
final class OldThings {

    /** @param kind {@code text}, {@code voice}, {@code category}, {@code role} or {@code other} */
    record Old(String id, String kind, String name) {
        boolean role() { return kind.equals("role"); }

        String label() {
            return switch (kind) {
                case "text" -> "#" + name;
                case "voice" -> "🔊 " + name;
                case "category" -> "📁 " + name;
                case "role" -> "@" + name;
                default -> "💠 " + name;
            };
        }
    }

    private OldThings() { }

    /** Everything that is left over. {@code keep} is one more id that is ours, or blank. Open tickets, the channels Discord itself needs and roles above the bot are never in it. */
    static List<Old> find(Guild guild, SetupPlanner.Plan plan, String keep) {
        Set<String> used = new HashSet<>(Set.of(keep));
        for (SetupPlanner.Item item : plan.items()) if (item.match() != null) used.add(item.match().id());

        List<Old> out = new ArrayList<>();
        for (GuildChannel channel : guild.getChannels()) {
            if (used.contains(channel.getId()) || needed(guild, channel)) continue;
            if (channel instanceof Category category && category.getChannels().stream().anyMatch(c -> needed(guild, c))) continue;
            out.add(new Old(channel.getId(), kind(channel.getType()), channel.getName()));
        }
        for (Role role : guild.getRoles()) {
            if (role.isManaged() || role.isPublicRole() || used.contains(role.getId()) || !guild.getSelfMember().canInteract(role)) continue;
            out.add(new Old(role.getId(), "role", role.getName()));
        }
        return out;
    }

    private static boolean needed(Guild guild, GuildChannel channel) {
        return channel.equals(guild.getRulesChannel()) || channel.equals(guild.getCommunityUpdatesChannel())
                || channel instanceof TextChannel text && TicketRules.ownerOf(text.getTopic()).isPresent();
    }

    private static String kind(ChannelType type) {
        return switch (type) {
            case TEXT -> "text";
            case VOICE -> "voice";
            case CATEGORY -> "category";
            default -> "other";
        };
    }

    /** The first ones whose names fit into this many characters. Only what was shown may be deleted. */
    static List<Old> fitting(List<Old> all, int maxChars) {
        List<Old> out = new ArrayList<>();
        int length = 0;
        for (Old one : all) {
            length += line(one).length();
            if (length > maxChars) break;
            out.add(one);
        }
        return out;
    }

    /** One line of the list. The name stands in a code span, so nothing in it can hide or change the line. */
    static String line(Old one) {
        return "`" + one.label().replace('`', '\'') + "`\n";
    }
}
