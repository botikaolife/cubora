package com.mcserver.discordbot.game.chat;

import com.mcserver.discordbot.game.social.SocialRules;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.server.ServerListPingEvent;

/**
 * The {@code visuals} module: the server-list MOTD ({@code visuals.motd}) and the tab list header and footer
 * ({@code visuals.tab-header}, {@code visuals.tab-footer}). An empty value leaves that part alone. {@code &} colours,
 * {@code |} for a new line, and {@code {online}}, {@code {max}} and {@code {player}} work. Switched off, the tab list
 * header and footer are cleared and the MOTD from server.properties applies again.
 */
public final class VisualsListener implements Listener {

    private final SettingsService settings;

    public VisualsListener(SettingsService settings) {
        this.settings = settings;
    }

    public void start() {
        for (Player p : Bukkit.getOnlinePlayers()) applyTab(p);
    }

    public void stop() {
        for (Player p : Bukkit.getOnlinePlayers()) p.setPlayerListHeaderFooter("", "");
    }

    /** Fills the placeholders. Pure. */
    public static String fill(String raw, int online, int max, String player) {
        return SocialRules.colour(raw.replace("{online}", Integer.toString(online)).replace("{max}", Integer.toString(max))
                .replace("{player}", player == null ? "" : player).replace("|", "\n"));
    }

    @EventHandler
    public void onPing(ServerListPingEvent event) {
        String motd = settings.get("visuals.motd");
        if (motd != null && !motd.isBlank()) event.setMotd(fill(motd, event.getNumPlayers(), event.getMaxPlayers(), null));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        applyTab(event.getPlayer());
    }

    private void applyTab(Player p) {
        String header = settings.get("visuals.tab-header");
        String footer = settings.get("visuals.tab-footer");
        if ((header == null || header.isBlank()) && (footer == null || footer.isBlank())) return;
        int online = Bukkit.getOnlinePlayers().size();
        int max = Bukkit.getMaxPlayers();
        p.setPlayerListHeaderFooter(header == null ? "" : fill(header, online, max, p.getName()),
                footer == null ? "" : fill(footer, online, max, p.getName()));
    }
}
