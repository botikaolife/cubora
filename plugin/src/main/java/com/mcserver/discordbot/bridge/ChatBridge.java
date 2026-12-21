package com.mcserver.discordbot.bridge;

import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.awt.Color;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Two-way bridge between Minecraft chat/events and a single Discord channel.
 * One instance is shared by the Bukkit-side listener (MinecraftBridgeListener,
 * MC -> Discord) and the JDA-side listener (MessageListener, Discord -> MC), so
 * the "which channel" and "is the bridge even configured" logic lives in
 * exactly one place.
 *
 * The channel can change while the server runs (see {@code /bridge}); it is
 * stored in the settings table and falls back to {@code bridge.channel-id}
 * from config.yml.
 */
public class ChatBridge {

    /** Value stored in the settings table when an admin switches the bridge off. */
    public static final String OFF = "off";
    /** Settings key holding the bridge channel ID. */
    public static final String SETTING_KEY = "bridge.channel-id";

    private static final Color NOTICE_GREEN = new Color(0x2e, 0xcc, 0x71);
    private static final Color NOTICE_RED = new Color(0xe7, 0x4c, 0x3c);

    /** Minecraft to Discord: a burst of 15, then one a second, so a flood cannot queue up for minutes. */
    private final BridgeThrottle outbound = new BridgeThrottle(15, 1000);
    /** Discord to Minecraft, per author: a burst of 5, then one every 2 seconds. */
    private final BridgeThrottle inbound = new BridgeThrottle(5, 2000);

    private final JavaPlugin plugin;
    private final BridgeSwitches switches;
    private volatile String chatChannelId;
    private volatile JDA jda;
    private volatile boolean warned;

    public ChatBridge(JavaPlugin plugin, String initialChannelId, BridgeSwitches switches) {
        this.plugin = plugin;
        this.switches = switches;
        this.chatChannelId = initialChannelId == null ? "" : initialChannelId;
    }

    /**
     * Picks the bridge channel: a stored setting wins ("off" disables the bridge),
     * otherwise the config.yml value is used.
     */
    public static String resolveChannelId(String stored, String configured) {
        if (stored == null || stored.isBlank()) return configured == null ? "" : configured;
        return stored.equalsIgnoreCase(OFF) ? "" : stored;
    }

    /** Module switch and per-event setting, read on every event so a change applies at once. */
    public boolean relays(BridgeEvent event) {
        return isEnabled() && switches.relays(event);
    }

    public boolean moduleOn() {
        return switches.moduleOn();
    }

    /** False when this Discord author is sending faster than the bridge relays. */
    public boolean allowFromDiscord(String authorId) {
        return inbound.allow(authorId, System.currentTimeMillis());
    }

    /** Set once JDA finishes building in onEnable - the bridge is inert until this is called. */
    public void setJda(JDA jda) {
        this.jda = jda;
    }

    /** Changes the bridge channel immediately. Pass blank to switch the bridge off. */
    public void setChannelId(String channelId) {
        this.chatChannelId = channelId == null ? "" : channelId;
        this.warned = false;
    }

    public String getChannelId() {
        return chatChannelId;
    }

    public boolean isEnabled() {
        String id = chatChannelId;
        return id != null && !id.isBlank();
    }

    public boolean isBridgeChannel(String channelId) {
        return isEnabled() && chatChannelId.equals(channelId);
    }

    private TextChannel channel() {
        String id = chatChannelId;
        JDA current = jda;
        if (current == null || id == null || id.isBlank()) return null;
        TextChannel c = current.getTextChannelById(id);
        // Before the gateway is connected the channel is simply not loaded yet.
        if (c == null && current.getStatus() == JDA.Status.CONNECTED) {
            warnOnce("the bridge channel " + id + " was not found. Pick another with /bridge.");
        }
        return c;
    }

    /** Plain text message that can never ping anyone. */
    public void sendToDiscord(String plainMessage) {
        TextChannel c = admit();
        if (c == null) return;
        try {
            c.sendMessage(plainMessage)
                    .setAllowedMentions(List.<Message.MentionType>of())
                    .queue(s -> warned = false, e -> warnOnce("could not post to Discord: " + e.getMessage()));
        } catch (RuntimeException e) {
            // Missing permissions are thrown here rather than passed to the failure callback.
            warnOnce("could not post to Discord: " + e.getMessage());
        }
    }

    public void sendEmbedToDiscord(MessageEmbed embed) {
        TextChannel c = admit();
        if (c == null) return;
        try {
            c.sendMessageEmbeds(embed)
                    .queue(s -> warned = false, e -> warnOnce("could not post to Discord: " + e.getMessage()));
        } catch (RuntimeException e) {
            warnOnce("could not post to Discord: " + e.getMessage());
        }
    }

    /**
     * Posts a start or stop notice as an embed. Not rate limited (there is one per run) and never pings.
     * {@code good} picks green (started) or red (stopped).
     */
    public void sendNotice(String text, boolean good) {
        TextChannel c = channel();
        if (c == null) return;
        try {
            c.sendMessageEmbeds(noticeEmbed(text, good))
                    .queue(s -> warned = false, e -> warnOnce("could not post to Discord: " + e.getMessage()));
        } catch (RuntimeException e) {
            warnOnce("could not post to Discord: " + e.getMessage());
        }
    }

    /**
     * Same as {@link #sendNotice} but waits up to {@code timeoutMillis} for Discord to take it, for the
     * moment the plugin is shutting down and a queued message would be lost. Returns whether it was sent.
     * Never throws; a failure is one console line.
     */
    public boolean sendNoticeAndWait(String text, boolean good, long timeoutMillis) {
        TextChannel c = channel();
        if (c == null) return false;
        try {
            c.sendMessageEmbeds(noticeEmbed(text, good)).submit().get(timeoutMillis, TimeUnit.MILLISECONDS);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception e) {
            // Timeout, missing permission, or a Discord error: the server must still stop.
            plugin.getLogger().warning("Chat bridge: could not post the stop notice: " + e.getMessage());
            return false;
        }
    }

    private static MessageEmbed noticeEmbed(String text, boolean good) {
        return EmbedUtil.base().setColor(good ? NOTICE_GREEN : NOTICE_RED).setDescription(text).build();
    }

    /** The channel to post in, or null when there is none or the message is over the rate. */
    private TextChannel admit() {
        TextChannel c = channel();
        if (c == null || !outbound.allow("out", System.currentTimeMillis())) return null;
        int skipped = outbound.takeDropped("out");
        if (skipped > 0) {
            try {
                c.sendMessage("*" + skipped + " bridge messages were skipped (too many at once).*").queue(s -> {}, e -> {});
            } catch (RuntimeException e) {
                warnOnce("could not post to Discord: " + e.getMessage());
            }
        }
        return c;
    }

    /** One console line per problem, not one per chat message. Cleared by a send that works. */
    private void warnOnce(String problem) {
        if (warned) return;
        warned = true;
        plugin.getLogger().warning("Chat bridge: " + problem);
    }

    /**
     * Called from the JDA gateway thread - hops back to the main server thread
     * since Bukkit's API isn't thread-safe otherwise. Both arguments must
     * already be sanitised (see {@link #sanitizeForMinecraft}).
     */
    public void sendToMinecraft(String senderName, String message) {
        Component line = Component.text("[Discord] ", NamedTextColor.BLUE)
                .append(Component.text(senderName, NamedTextColor.WHITE))
                .append(Component.text(": ", NamedTextColor.GRAY))
                .append(Component.text(message, NamedTextColor.WHITE));
        // Scheduling on a disabled plugin throws; the gateway can still deliver during shutdown.
        if (!plugin.isEnabled()) return;
        Bukkit.getScheduler().runTask(plugin, () -> Bukkit.getServer().sendMessage(line));
    }

    /** See {@link BridgeInbound#sanitize}. */
    public static String sanitizeForMinecraft(String input, int maxLength) {
        return BridgeInbound.sanitize(input, maxLength);
    }
}
