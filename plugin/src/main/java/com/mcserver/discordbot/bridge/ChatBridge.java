package com.mcserver.discordbot.bridge;

import net.dv8tion.jda.api.entities.Guild;
import com.mcserver.discordbot.util.SettingsStore;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import java.util.ArrayList;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import com.mcserver.discordbot.linking.SkinRender;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.awt.Color;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Two-way bridge between Minecraft chat/events and one Discord channel in each connected Discord server.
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
    /** One webhook per channel. */
    private final Map<String, PlayerWebhook> webhooks = new ConcurrentHashMap<>();
    private final boolean playerHeads;
    private volatile List<String> channelIds;
    /** How long the last Minecraft chat line took to be accepted by Discord, or -1. */
    private volatile long lastDelayMillis = -1;
    private volatile JDA jda;
    private volatile boolean warned;

    public ChatBridge(JavaPlugin plugin, String initialChannelId, BridgeSwitches switches, boolean playerHeads) {
        this.plugin = plugin;
        this.switches = switches;
        this.playerHeads = playerHeads;
        this.channelIds = split(initialChannelId);
    }

    /**
     * Picks the bridge channel: a stored setting wins ("off" disables the bridge),
     * otherwise the config.yml value is used.
     */
    public static String resolveChannelId(String stored, String configured) {
        if (stored == null || stored.isBlank()) return configured == null ? "" : configured;
        return stored.equalsIgnoreCase(OFF) ? "" : stored;
    }

    /** The channels for what each Discord server stored; a comma separated list. {@code off} rows are left out. */
    public static String resolveChannels(List<String> stored, String configured) {
        if (stored == null || stored.isEmpty()) return configured == null ? "" : configured;
        return String.join(",", stored.stream().filter(id -> !id.isBlank() && !id.equalsIgnoreCase(OFF)).distinct().toList());
    }

    private static List<String> split(String ids) {
        if (ids == null) return List.of();
        return java.util.Arrays.stream(ids.split(",")).map(String::strip).filter(id -> !id.isEmpty()).distinct().toList();
    }

    /** Module switch and per-event setting, read on every event so a change applies at once. */
    public boolean relays(BridgeEvent event) {
        return isEnabled() && switches.relays(event);
    }

    public boolean silent(BridgeEvent event) {
        return switches.silent(event);
    }

    public boolean worldTag() {
        return switches.worldTag();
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

    /** Replaces all bridge channels immediately. Pass blank to switch the bridge off. Several are comma separated. */
    public void setChannelId(String ids) {
        this.channelIds = split(ids);
        this.warned = false;
    }

    /** Every bridge channel, comma separated; blank when there is none. */
    public String getChannelId() {
        return String.join(",", channelIds);
    }

    public List<String> channelIds() {
        return channelIds;
    }

    public boolean isEnabled() {
        return !channelIds.isEmpty();
    }

    public boolean isBridgeChannel(String channelId) {
        return channelIds.contains(channelId);
    }

    /** The bridge channel of this Discord server, or null. */
    public String channelIn(Guild guild) {
        for (String id : channelIds) if (guild.getTextChannelById(id) != null) return id;
        return null;
    }

    /**
     * Gives one Discord server its bridge channel, or takes it away when {@code channelId} is null, and stores that.
     * Each Discord server has its own, so this never moves another server's channel.
     */
    public void choose(SettingsStore settings, Guild guild, String channelId) {
        List<String> next = new ArrayList<>();
        for (String id : channelIds) {
            if (guild.getTextChannelById(id) != null) continue;
            next.add(id);
            // A channel that came from config.yml gets its own row, so it survives the next start.
            TextChannel other = guild.getJDA().getTextChannelById(id);
            if (other != null) settings.set(other.getGuild().getId(), SETTING_KEY, id);
        }
        if (channelId != null) next.add(channelId);
        settings.set(guild.getId(), SETTING_KEY, channelId == null ? OFF : channelId);
        setChannelId(String.join(",", next));
    }

    /** The bridge channels that are there now. */
    private List<TextChannel> channels() {
        JDA current = jda;
        List<TextChannel> out = new ArrayList<>();
        if (current == null) return out;
        for (String id : channelIds) {
            TextChannel c = current.getTextChannelById(id);
            if (c != null) out.add(c);
            // Before the gateway is connected the channel is simply not loaded yet.
            else if (current.getStatus() == JDA.Status.CONNECTED) warnOnce("the bridge channel " + id + " was not found. Pick another with /bridge.");
        }
        return out;
    }

    /** One line of Minecraft chat, under the player's own name and head when that is switched on and allowed. */
    public void sendChat(String playerName, UUID playerId, String message) {
        sendChat(playerName, playerId, message, "");
    }

    /** @param world the world it was said in, shown small under the line; blank for none */
    public void sendChat(String playerName, UUID playerId, String message, String world) {
        String tag = world.isBlank() ? "" : "\n-# " + BridgeFormat.escapeMarkdown(world);
        long started = System.nanoTime();
        Runnable sent = () -> lastDelayMillis = (System.nanoTime() - started) / 1_000_000;
        for (TextChannel c : admit()) {
            Runnable plain = () -> post(c, BridgeFormat.chat(playerName, message) + tag, sent);
            if (playerHeads) {
                webhook(c).send(c, playerName, SkinRender.avatar(playerId, playerName, 128), BridgeFormat.message(message) + tag, sent, plain, this::warnOnce);
            } else {
                plain.run();
            }
        }
    }

    /**
     * A line said in one bridge channel, repeated in the others, so people in different Discord servers can talk to
     * each other. Webhook and bot messages are never relayed again, so it cannot loop.
     */
    public void relayAcross(String from, String name, String avatarUrl, String serverName, String message) {
        if (channelIds.size() < 2 || message.isBlank()) return;
        String shown = name + " (" + serverName + ")";
        for (TextChannel c : channels()) {
            if (c.getId().equals(from)) continue;
            // Already Discord text, so it is not escaped (that would break links); nothing in it can ping.
            webhook(c).send(c, shown.length() > 80 ? shown.substring(0, 80) : shown, avatarUrl,
                    message.length() > 2000 ? message.substring(0, 2000) : message,
                    () -> { }, () -> post(c, BridgeFormat.chat(shown, message), () -> { }), this::warnOnce);
        }
    }

    private PlayerWebhook webhook(TextChannel c) {
        return webhooks.computeIfAbsent(c.getId(), id -> new PlayerWebhook());
    }

    /** Milliseconds the last Minecraft chat line took to reach Discord, or -1 when there was none yet. */
    public long lastDelayMillis() {
        return lastDelayMillis;
    }

    public static final Color JOINED = new Color(0x2e, 0xcc, 0x71);
    public static final Color LEFT = new Color(0xf3, 0x9c, 0x12);
    public static final Color DIED = new Color(0xe7, 0x4c, 0x3c);
    public static final Color ADVANCED = new Color(0x9b, 0x59, 0xb6);

    /** What happens in the game, as a small coloured card, so that it stands apart from the talk. */
    public void sendEvent(String line, Color color, boolean silent) {
        MessageEmbed card = new net.dv8tion.jda.api.EmbedBuilder().setColor(color).setDescription(line).build();
        for (TextChannel c : admit()) {
            try {
                c.sendMessageEmbeds(card).setSuppressedNotifications(silent)
                        .queue(s -> warned = false, e -> warnOnce("could not post to Discord: " + e.getMessage()));
            } catch (RuntimeException e) {
                warnOnce("could not post to Discord: " + e.getMessage());
            }
        }
    }

    /** Plain text message that can never ping anyone. */
    private void post(TextChannel c, String plainMessage, Runnable sent) {
        try {
            c.sendMessage(plainMessage)
                    .setAllowedMentions(List.<Message.MentionType>of())
                    .queue(s -> {
                        warned = false;
                        sent.run();
                    }, e -> warnOnce("could not post to Discord: " + e.getMessage()));
        } catch (RuntimeException e) {
            // Missing permissions are thrown here rather than passed to the failure callback.
            warnOnce("could not post to Discord: " + e.getMessage());
        }
    }

    /**
     * Posts a start or stop notice as an embed. Not rate limited (there is one per run) and never pings.
     * {@code good} picks green (started) or red (stopped).
     */
    public void sendNotice(String text, boolean good) {
        for (TextChannel c : channels()) {
            try {
                c.sendMessageEmbeds(noticeEmbed(text, good))
                        .setSuppressedNotifications(silent(BridgeEvent.SERVER))
                        .queue(s -> warned = false, e -> warnOnce("could not post to Discord: " + e.getMessage()));
            } catch (RuntimeException e) {
                warnOnce("could not post to Discord: " + e.getMessage());
            }
        }
    }

    /**
     * Same as {@link #sendNotice} but waits up to {@code timeoutMillis} for Discord to take it, for the
     * moment the plugin is shutting down and a queued message would be lost. Returns whether it was sent.
     * Never throws; a failure is one console line.
     */
    public boolean sendNoticeAndWait(String text, boolean good, long timeoutMillis) {
        List<TextChannel> channels = channels();
        if (channels.isEmpty()) return false;
        try {
            var sends = channels.stream()
                    .map(c -> c.sendMessageEmbeds(noticeEmbed(text, good)).setSuppressedNotifications(silent(BridgeEvent.SERVER)).submit()).toList();
            java.util.concurrent.CompletableFuture.allOf(sends.toArray(java.util.concurrent.CompletableFuture[]::new))
                    .get(timeoutMillis, TimeUnit.MILLISECONDS);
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

    /** The channels to post in; empty when there is none or the message is over the rate. */
    private List<TextChannel> admit() {
        List<TextChannel> channels = channels();
        if (channels.isEmpty() || !outbound.allow("out", System.currentTimeMillis())) return List.of();
        int skipped = outbound.takeDropped("out");
        if (skipped > 0) {
            for (TextChannel c : channels) post(c, "*" + skipped + " bridge messages were skipped (too many at once).*", () -> { });
        }
        return channels;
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
        sendToMinecraft(senderName, List.of(new BridgeInbound.Part(message, null)));
    }

    /** The same with links and pictures as short words to click. */
    public void sendToMinecraft(String senderName, List<BridgeInbound.Part> message) {
        TextComponent.Builder line = Component.text()
                .append(Component.text("[Discord] ", NamedTextColor.BLUE))
                .append(Component.text(senderName, NamedTextColor.WHITE))
                .append(Component.text(": ", NamedTextColor.GRAY));
        boolean first = true;
        for (BridgeInbound.Part part : message) {
            if (!first) line.append(Component.space());
            first = false;
            line.append(part.url() == null ? Component.text(part.text(), NamedTextColor.WHITE)
                    : Component.text(part.text(), NamedTextColor.AQUA)
                            .hoverEvent(HoverEvent.showText(Component.text(part.url())))
                            .clickEvent(ClickEvent.openUrl(part.url())));
        }
        Component built = line.build();
        // Scheduling on a disabled plugin throws; the gateway can still deliver during shutdown.
        if (!plugin.isEnabled()) return;
        Bukkit.getScheduler().runTask(plugin, () -> Bukkit.getServer().sendMessage(built));
    }

    /** See {@link BridgeInbound#sanitize}. */
    public static String sanitizeForMinecraft(String input, int maxLength) {
        return BridgeInbound.sanitize(input, maxLength);
    }
}
