package com.mcserver.discordbot.linking;

import com.destroystokyo.paper.profile.PlayerProfile;
import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

/** Tells {@link SkinRender} which skin each player wears, also one that a skin plugin gave them. */
public final class SkinWatch implements Listener {

    private final Plugin plugin;

    public SkinWatch(Plugin plugin) {
        this.plugin = plugin;
    }

    /** Also for those who are on already, after a reload. */
    public void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getOnlinePlayers().forEach(this::look);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        look(event.getPlayer());
    }

    /** A skin may have changed since the join. Before the chat bridge reads it. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        SkinRender.remember(event.getPlayer().getUniqueId(), event.getPlayer().getPlayerProfile().getTextures().getSkin());
    }

    private void look(Player player) {
        SkinRender.called(player.getUniqueId(), player.getName());
        if (SkinRender.remember(player.getUniqueId(), player.getPlayerProfile().getTextures().getSkin())) return;
        // A server without Microsoft accounts knows no skins: ask Mojang for the account with this name, off the main thread.
        String name = player.getName();
        java.util.UUID id = player.getUniqueId();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            PlayerProfile profile = Bukkit.createProfile(null, name);
            if (profile.complete(true, true)) SkinRender.remember(id, profile.getTextures().getSkin());
        });
    }
}
