package com.mcserver.discordbot.guild.logs;

import com.mcserver.discordbot.bridge.BridgeFormat;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.ServerCommandEvent;

/**
 * What happens in Minecraft, for the Discord log channel: what operators do, and for those who switch it on also joins, leaves, deaths, advancements, kicks, game mode and
 * world changes, and every command typed by a player or on the console. Lines wait a few seconds and go out together.
 * Registered only while the logs module runs.
 */
public final class GameLog implements Listener {

    private static final int MAX_WAITING = 400;

    private final List<String> game = new ArrayList<>();
    private final List<String> commands = new ArrayList<>();
    private final List<String> operators = new ArrayList<>();
    /** Who got or lost operator. Shown in red. */
    private final List<String> alerts = new ArrayList<>();
    private int dropped;

    private synchronized void add(List<String> to, String line) {
        if (to.size() >= MAX_WAITING) dropped++;
        else to.add(line);
    }

    /** What waits, handed out once. */
    record Batch(List<String> game, List<String> commands, List<String> operators, List<String> alerts) { }

    synchronized Batch take() {
        if (dropped > 0) {
            game.add("*" + dropped + " more lines were left out (too many at once).*");
            dropped = 0;
        }
        Batch batch = new Batch(List.copyOf(game), List.copyOf(commands), List.copyOf(operators), List.copyOf(alerts));
        alerts.clear();
        game.clear();
        commands.clear();
        operators.clear();
        return batch;
    }

    /** Forgets what waits, when the module stops. */
    public synchronized void discard() {
        take();
    }

    private static String name(Player player) {
        return BridgeFormat.escapeMarkdown(player.getName());
    }

    private static String plain(Component text) {
        return text == null ? "" : BridgeFormat.escapeMarkdown(PlainTextComponentSerializer.plainText().serialize(text).replaceAll("\\s+", " "));
    }

    private static String where(Location at) {
        return BridgeFormat.escapeMarkdown(at.getWorld().getName()) + " " + at.getBlockX() + " " + at.getBlockY() + " " + at.getBlockZ();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        add(game, name(e.getPlayer()) + " joined");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        add(game, name(e.getPlayer()) + " left");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent e) {
        add(game, plain(e.deathMessage()) + " (" + where(e.getEntity().getLocation()) + ")");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKick(PlayerKickEvent e) {
        add(operators, name(e.getPlayer()) + " was kicked: " + plain(e.reason()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGameMode(PlayerGameModeChangeEvent e) {
        add(operators, name(e.getPlayer()) + " went to " + e.getNewGameMode().name().toLowerCase(java.util.Locale.ROOT));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) {
        add(game, name(e.getPlayer()) + " went to " + BridgeFormat.escapeMarkdown(e.getPlayer().getWorld().getName()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAdvancement(PlayerAdvancementDoneEvent e) {
        if (e.getAdvancement().getDisplay() == null || e.message() == null) return;
        add(game, plain(e.message()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        String line = name(e.getPlayer()) + ": " + BridgeFormat.escapeMarkdown(GameLines.command(e.getMessage()))
                + (e.isCancelled() ? " (blocked)" : "");
        add(commands, line);
        String staff = GameLines.staffCommand(e.getMessage());
        // Someone without the right only gets a refusal, so nothing happened.
        if (staff != null && !e.isCancelled() && (e.getPlayer().isOp() || e.getPlayer().hasPermission("minecraft.command." + staff))) {
            staffAction(e.getMessage(), name(e.getPlayer()), line);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onConsole(ServerCommandEvent e) {
        String by = BridgeFormat.escapeMarkdown(e.getSender().getName());
        String line = by + ": " + BridgeFormat.escapeMarkdown(GameLines.command(e.getCommand()));
        add(commands, line);
        if (GameLines.staffCommand(e.getCommand()) != null) staffAction(e.getCommand(), by, line);
    }

    private void staffAction(String typed, String by, String line) {
        String operator = GameLines.operatorChange(typed, by);
        if (operator != null) add(alerts, BridgeFormat.escapeMarkdown(operator));
        else add(operators, line);
    }
}
