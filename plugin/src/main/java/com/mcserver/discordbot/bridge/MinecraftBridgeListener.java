package com.mcserver.discordbot.bridge;

import com.mcserver.discordbot.game.login.LoggedInEvent;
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


/**
 * Bukkit side of the chat bridge (Minecraft -> Discord). Uses Paper's
 * Adventure-based events; formatting lives in {@link BridgeFormat}.
 * Every handler checks the bridge switches per event, so the channel and the
 * toggles can change while the server runs.
 */
public class MinecraftBridgeListener implements Listener {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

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
        bridge.sendChat(event.getPlayer().getName(), event.getPlayer().getUniqueId(), text,
                bridge.worldTag() ? BridgeFormat.worldName(event.getPlayer().getWorld().getName()) : "");
    }

    // A plugin that blanks the join message (vanish) is hiding the player, so Discord stays quiet too.
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        if (!bridge.relays(BridgeEvent.JOIN_QUIT) || event.joinMessage() == null) return;
        bridge.sendEvent(BridgeFormat.joined(event.getPlayer().getName()), ChatBridge.JOINED, bridge.silent(BridgeEvent.JOIN_QUIT));
    }

    /** On a server with password login the join message comes once they are logged in. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onLoggedIn(LoggedInEvent event) {
        if (bridge.relays(BridgeEvent.JOIN_QUIT)) bridge.sendEvent(BridgeFormat.joined(event.getPlayer().getName()), ChatBridge.JOINED, bridge.silent(BridgeEvent.JOIN_QUIT));
    }

    // A plugin that blanks the quit message (vanish) is hiding the player, so Discord stays quiet too.
    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        if (!bridge.relays(BridgeEvent.JOIN_QUIT) || event.quitMessage() == null) return;
        bridge.sendEvent(BridgeFormat.left(event.getPlayer().getName()), ChatBridge.LEFT, bridge.silent(BridgeEvent.JOIN_QUIT));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        if (!bridge.relays(BridgeEvent.DEATHS)) return;
        Component message = event.deathMessage();
        if (message == null) return;
        String text = BridgeFormat.death(PLAIN.serialize(message));
        if (text.isBlank()) return;
        bridge.sendEvent(text, ChatBridge.DIED, false);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAdvancement(PlayerAdvancementDoneEvent event) {
        if (!bridge.relays(BridgeEvent.ADVANCEMENTS)) return;

        AdvancementDisplay display = event.getAdvancement().getDisplay();
        // Recipe unlocks fire this event too but have no display - skip the noise.
        // No message means the announceAdvancements gamerule or another plugin silenced it.
        if (display == null || !display.doesAnnounceToChat() || event.message() == null) return;

        String title = PLAIN.serialize(display.title());
        bridge.sendEvent(BridgeFormat.advancement(event.getPlayer().getName(), title), ChatBridge.ADVANCED, false);
    }
}
