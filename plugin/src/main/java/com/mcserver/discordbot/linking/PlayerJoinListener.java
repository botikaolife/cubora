package com.mcserver.discordbot.linking;

import com.mcserver.discordbot.game.group.Clickable;
import com.mcserver.discordbot.game.util.Msg;
import net.dv8tion.jda.api.JDA;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Keeps the last-known username per player up to date (used by account linking and {@code !stats}).
 * If a linked player changed their Minecraft name, their Discord nickname follows.
 * Also shows the optional "link your Discord" prompt to players who are not linked and have not skipped.
 */
public class PlayerJoinListener implements Listener {

    /** About 3 seconds, so the prompt is not buried under join spam. */
    private static final long PROMPT_DELAY_TICKS = 60L;

    private final JavaPlugin plugin;
    private final LinkStore linkStore;
    private final LinkPromptStore promptStore;
    private final Supplier<JDA> jda;
    private final boolean promptOnJoin;

    public PlayerJoinListener(JavaPlugin plugin, LinkStore linkStore, LinkPromptStore promptStore,
                              Supplier<JDA> jda, boolean promptOnJoin) {
        this.plugin = plugin;
        this.linkStore = linkStore;
        this.promptStore = promptStore;
        this.jda = jda;
        this.promptOnJoin = promptOnJoin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        linkStore.recordPlayerAsync(uuid, event.getPlayer().getName(),
                (discordId, newName) -> NicknameSync.syncAll(jda.get(), discordId, newName));

        if (!promptOnJoin || !linkStore.policy().open()) return;
        // The lookup runs on the database thread; only the message itself goes back to the main thread.
        promptStore.shouldPromptAsync(linkStore, uuid, needsPrompt -> {
            if (!needsPrompt) return;
            try {
                Bukkit.getScheduler().runTaskLater(plugin, () -> sendPrompt(uuid), PROMPT_DELAY_TICKS);
            } catch (IllegalStateException e) {
                // Plugin is shutting down - nothing to do.
            }
        });
    }

    private void sendPrompt(UUID uuid) {
        JDA api = jda.get();
        if (api == null || api.getStatus() != JDA.Status.CONNECTED) return; // no point offering a link the bot cannot complete
        Player player = Bukkit.getPlayer(uuid);
        if (player != null && player.isOnline()) {
            if (Clickable.mustType(player)) Msg.info(player, "Link your Discord account: type /link for a code, or /link skip to stop being asked.");
            else player.sendMessage(LinkPrompt.message());
        }
    }
}
