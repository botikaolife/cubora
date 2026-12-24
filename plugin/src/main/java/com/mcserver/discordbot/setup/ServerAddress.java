package com.mcserver.discordbot.setup;

import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;

import java.util.EnumSet;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Shows people on Discord what to type into Minecraft: in the how-to-join message, as the name of a locked voice channel
 * at the top, and as a message when it changes.
 */
final class ServerAddress {

    /** A name or number, with a port if there is one. */
    private static final Pattern FORM = Pattern.compile("[A-Za-z0-9](?:[A-Za-z0-9.-]{0,88}[A-Za-z0-9])?(?::\\d{1,5})?|\\[[0-9A-Fa-f:]{2,45}](?::\\d{1,5})?");

    private ServerAddress() { }

    /** Why this can't be an address, or null. Blank is fine: it takes the address away. */
    static String problem(String text) {
        return text.isEmpty() || FORM.matcher(text).matches() ? null : "An address looks like play.example.com or 203.0.113.5:25565, without spaces.";
    }

    /** Tells everyone. @param ids what /setup made there. @param first there was none before */
    static void announce(Guild guild, SetupService service, Map<String, String> ids, String address, boolean first) {
        String chat = service.chatChannel(guild);
        TextChannel channel = text(guild, ids.get("announcements"));
        if (channel == null) channel = text(guild, chat != null ? chat : ids.get(Blueprint.CHAT));
        if (channel == null) return;
        channel.sendMessageEmbeds(EmbedUtil.base().setTimestamp(null).setTitle(first ? "📍 This is how you join" : "📍 The server address has changed")
                .setDescription("```\n" + address + "\n```" + (first ? "In Minecraft: **Multiplayer**, **Add Server**, then paste it into **Server Address**."
                        : "The old one does not work any more. In Minecraft choose the server, press **Edit** and paste this one.")).build()).queue(ok -> { }, err -> { });
    }

    private static TextChannel text(Guild guild, String id) {
        TextChannel channel = id == null ? null : guild.getTextChannelById(id);
        return channel != null && channel.canTalk() ? channel : null;
    }

    /** Renames the locked voice channel, or makes it the first time. One an admin deleted is not made again. */
    static void show(Guild guild, SetupService service, String address) {
        String id = service.addressChannel(guild.getId());
        String name = address.isEmpty() ? "📍 No address yet" : "📍 " + address;
        if (!id.isBlank()) {
            VoiceChannel channel = guild.getVoiceChannelById(id);
            if (channel != null && !channel.getName().equals(name) && guild.getSelfMember().hasPermission(channel, Permission.MANAGE_CHANNEL)) {
                channel.getManager().setName(name).queue(ok -> { }, err -> { });
            }
            return;
        }
        if (address.isEmpty() || !guild.getSelfMember().hasPermission(Permission.MANAGE_CHANNEL, Permission.MANAGE_ROLES, Permission.VOICE_CONNECT)) return;
        guild.createVoiceChannel(name).setPosition(0)
                .addPermissionOverride(guild.getSelfMember(), EnumSet.of(Permission.VOICE_CONNECT, Permission.MANAGE_CHANNEL), EnumSet.noneOf(Permission.class))
                .addPermissionOverride(guild.getPublicRole(), EnumSet.of(Permission.VIEW_CHANNEL), EnumSet.of(Permission.VOICE_CONNECT))
                .queue(made -> service.storeAddressChannel(guild.getId(), made.getId()), err -> { });
    }
}
