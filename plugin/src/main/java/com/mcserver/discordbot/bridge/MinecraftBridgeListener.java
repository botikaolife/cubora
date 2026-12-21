package com.mcserver.discordbot.bridge;

import com.mcserver.discordbot.util.EmbedUtil;
import io.papermc.paper.advancement.AdvancementDisplay;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.awt.Color;

/**
 * Bukkit side of the chat bridge (Minecraft -> Discord). Uses Paper's
 * Adventure-based events; formatting lives in {@link BridgeFormat}.
 * Every handler checks the bridge switches per event, so the channel and the
 * toggles can change while the server runs.
 */
public class MinecraftBridgeListener implements Listener {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static final Color GREEN = new Color(0x2e, 0xcc, 0x71);
    private static final Color RED = new Color(0xe7, 0x4c, 0x3c);

    private final ChatBridge bridge;

    public MinecraftBridgeListener(ChatBridge bridge) {
        this.bridge = bridge;
    }

    // MONITOR + ignoreCancelled: only relay messages that really went out.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        if (!bridge.relays(BridgeEvent.CHAT)) return;
        String text = PLAIN.serialize(event.message()).trim();
        if (text.isEmpty()) return;
        bridge.sendToDiscord(BridgeFormat.chat(event.getPlayer().getName(), text));
    }

    // A plugin that blanks the join message (vanish) is hiding the player, so Discord stays quiet too.
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        if (!bridge.relays(BridgeEvent.JOIN_QUIT) || event.joinMessage() == null) return;
        bridge.sendEmbedToDiscord(EmbedUtil.base()
                .setColor(GREEN)
                .setDescription(BridgeFormat.joined(event.getPlayer().getName()))
                .build());
    }

    // A plugin that blanks the quit message (vanish) is hiding the player, so Discord stays quiet too.
    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        if (!bridge.relays(BridgeEvent.JOIN_QUIT) || event.quitMessage() == null) return;
        bridge.sendEmbedToDiscord(EmbedUtil.base()
                .setColor(RED)
                .setDescription(BridgeFormat.left(event.getPlayer().getName()))
                .build());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        if (!bridge.relays(BridgeEvent.DEATHS)) return;
        Component message = event.deathMessage();
        if (message == null) return;
        String text = BridgeFormat.death(PLAIN.serialize(message));
        if (text.isBlank()) return;
        bridge.sendEmbedToDiscord(EmbedUtil.base().setDescription(text).build());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAdvancement(PlayerAdvancementDoneEvent event) {
        if (!bridge.relays(BridgeEvent.ADVANCEMENTS)) return;

        AdvancementDisplay display = event.getAdvancement().getDisplay();
        // Recipe unlocks fire this event too but have no display - skip the noise.
        // No message means the announceAdvancements gamerule or another plugin silenced it.
        if (display == null || !display.doesAnnounceToChat() || event.message() == null) return;

        String title = PLAIN.serialize(display.title());
        bridge.sendEmbedToDiscord(EmbedUtil.base()
                .setDescription(BridgeFormat.advancement(event.getPlayer().getName(), title))
                .build());
    }
}
