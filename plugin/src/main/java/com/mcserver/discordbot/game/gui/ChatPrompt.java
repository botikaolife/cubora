package com.mcserver.discordbot.game.gui;

import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Asks a player for a text: they type it in chat, and nobody else sees that message. */
public final class ChatPrompt implements Listener {

    private static final long LASTS_MS = 2 * 60_000;

    private record Question(Consumer<String> then, long until) { }

    private static final Map<UUID, Question> OPEN = new ConcurrentHashMap<>();

    private final Plugin plugin;

    public ChatPrompt(Plugin plugin) {
        this.plugin = plugin;
    }

    /** @param then gets the text on the main thread, also when it is empty; not called when the player cancels */
    public static void ask(Player player, String question, Consumer<String> then) {
        MenuManager.close(player);
        OPEN.put(player.getUniqueId(), new Question(then, System.currentTimeMillis() + LASTS_MS));
        Msg.raw(player, "§e" + question);
        Msg.raw(player, "§7Type it in chat. §fdefault §7goes back to the default, §fcancel §7leaves it as it is.");
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        Player player = e.getPlayer();
        Question asked = OPEN.remove(player.getUniqueId());
        if (asked == null || System.currentTimeMillis() > asked.until()) return;
        e.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();
        Tasks.sync(plugin, () -> {
            if (!player.isOnline()) return;
            if (text.equalsIgnoreCase("cancel")) Msg.info(player, "Nothing was changed.");
            else asked.then().accept(text.equalsIgnoreCase("default") ? "" : text);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        OPEN.remove(e.getPlayer().getUniqueId());
    }
}
