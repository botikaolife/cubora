package com.mcserver.discordbot.game.chat;

import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.mode.ModeWorlds;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The {@code chatfilter} module: blocked words, capitals, links and repeated/fast messages, each with its own switch
 * ({@code chatfilter.words}, {@code .caps}, {@code .links}, {@code .spam}). Players with {@value #BYPASS} are not
 * filtered. Runs early so the chat bridge and the chat format see the filtered text. The listener is the module.
 */
public final class ChatFilterListener implements Listener {

    public static final String BYPASS = "cubora.chatfilter.bypass";

    private final SettingsService settings;
    private final GameConfig config;
    private final Map<UUID, ChatFilterRules.Last> last = new ConcurrentHashMap<>();

    public ChatFilterListener(SettingsService settings, GameConfig config) {
        this.settings = settings;
        this.config = config;
    }

    public void clear() {
        last.clear();
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (player.hasPermission(BYPASS)) return;
        String text = PlainTextComponentSerializer.plainText().serialize(event.message());
        ChatFilterRules.Checks checks = new ChatFilterRules.Checks(
                settings.getBoolean("chatfilter.words"), config.strings("chatfilter.blocked-words"),
                settings.getBoolean("chatfilter.caps"), (int) settings.getInt("chatfilter.caps-percent"),
                settings.getBoolean("chatfilter.links"),
                // In the lobby people wait and say the same thing twice, which is no harm.
                settings.getBoolean("chatfilter.spam") && !player.getWorld().getName().equals(ModeWorlds.hub()), settings.getInt("chatfilter.repeat-seconds"));
        long now = System.currentTimeMillis();
        ChatFilterRules.Verdict verdict = ChatFilterRules.check(text, checks, last.get(player.getUniqueId()), now);
        if (verdict.blocked()) {
            event.setCancelled(true);
            Msg.err(player, verdict.reason());
            return;
        }
        last.put(player.getUniqueId(), new ChatFilterRules.Last(text, now));
        if (!verdict.text().equals(text)) event.message(Component.text(verdict.text()));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        last.remove(event.getPlayer().getUniqueId());
    }
}
