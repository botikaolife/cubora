package com.mcserver.discordbot.game.teleport;

import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Msg;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * /tpa and /tpahere requests. A player has at most one outgoing request; a target can hold several
 * incoming ones (answer with /tpaccept [player]). Requests expire, and vanish when either side leaves.
 * Main-thread only.
 */
public final class TpaService implements Listener {

    public static final String PERM_BYPASS_COOLDOWN = TeleportService.PERM_BYPASS_COOLDOWN;

    private final Plugin plugin;
    private final GameConfig config;
    private final TeleportService teleports;
    private final TpaRegistry registry = new TpaRegistry();
    /** Expiry timers, one per live request. */
    private final Map<TpaRegistry.Request, BukkitTask> timers = new HashMap<>();

    public TpaService(Plugin plugin, GameConfig config, TeleportService teleports) {
        this.plugin = plugin;
        this.config = config;
        this.teleports = teleports;
    }

    public void send(Player sender, Player target, TpaRegistry.Type type) {
        UUID from = sender.getUniqueId();
        if (from.equals(target.getUniqueId())) {
            Msg.err(sender, "You can't send a request to yourself.");
            return;
        }
        if (sender.isDead() || target.isDead()) {
            Msg.err(sender, "You can't send a request while either of you is dead.");
            return;
        }
        // /tpa moves the sender, so the sender's own /tpa cooldown applies now. For /tpahere the target moves and
        // their cooldown is checked when they accept.
        if (type == TpaRegistry.Type.TPA && !teleports.checkCooldown(sender, "tpa")) return;
        if (!sender.hasPermission(PERM_BYPASS_COOLDOWN)) {
            long wait = registry.sendWaitSeconds(from, Math.max(0, config.integer("tpa.request-cooldown-seconds", 5)));
            if (wait > 0) {
                Msg.err(sender, "Wait " + wait + "s before sending another request.");
                return;
            }
        }

        cancelOutgoing(sender, false);
        int timeout = Math.max(5, config.integer("tpa.request-timeout-seconds", 60));
        TpaRegistry.Request request = registry.put(from, target.getUniqueId(), type, timeout);
        timers.put(request, Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!registry.isCurrent(request)) return;
            drop(request);
            Player s = Bukkit.getPlayer(request.from());
            Player t = Bukkit.getPlayer(request.to());
            if (s != null) Msg.info(s, "Your teleport request to " + (t != null ? t.getName() : "that player") + " expired.");
        }, timeout * 20L));

        Msg.ok(sender, "Request sent to " + target.getName() + ". It expires in " + timeout + "s. Cancel with /tpcancel.");
        String what = type == TpaRegistry.Type.TPA ? " wants to teleport to you." : " wants you to teleport to them.";
        target.sendMessage(Component.text("[Minecord] ", NamedTextColor.AQUA)
                .append(Component.text(sender.getName() + what, NamedTextColor.GRAY)));
        target.sendMessage(Component.text("            ")
                .append(Component.text("[Accept]", NamedTextColor.GREEN, TextDecoration.BOLD)
                        .clickEvent(ClickEvent.runCommand("/tpaccept " + sender.getName()))
                        .hoverEvent(HoverEvent.showText(Component.text("Click to accept"))))
                .append(Component.text("  "))
                .append(Component.text("[Deny]", NamedTextColor.RED, TextDecoration.BOLD)
                        .clickEvent(ClickEvent.runCommand("/tpdeny " + sender.getName()))
                        .hoverEvent(HoverEvent.showText(Component.text("Click to deny")))));
    }

    /** The request to answer: the named sender's, or the most recent one when no name is given. Null (with a message) if none. */
    private TpaRegistry.Request pick(Player target, String senderName) {
        List<TpaRegistry.Request> list = registry.incoming(target.getUniqueId());
        if (list.isEmpty()) {
            Msg.err(target, "You have no pending teleport requests.");
            return null;
        }
        if (senderName == null) return list.get(list.size() - 1);
        for (TpaRegistry.Request r : list) {
            Player s = Bukkit.getPlayer(r.from());
            if (s != null && s.getName().equalsIgnoreCase(senderName)) return r;
        }
        Msg.err(target, "No pending request from " + senderName + ".");
        return null;
    }

    public void accept(Player target, String senderName) {
        TpaRegistry.Request request = pick(target, senderName);
        if (request == null) return;
        Player sender = Bukkit.getPlayer(request.from());
        if (sender == null) {
            drop(request);
            Msg.err(target, "That player went offline.");
            return;
        }
        if (sender.isDead() || target.isDead()) {
            drop(request);
            Msg.err(target, "The request was dropped because one of you is dead.");
            return;
        }
        boolean toTarget = request.type() == TpaRegistry.Type.TPA;
        Player mover = toTarget ? sender : target;
        long wait = teleports.cooldownRemaining(mover, "tpa");
        if (wait > 0) {
            // keep the request: it can still be accepted once the cooldown is over (until it expires)
            Msg.err(target, (mover == target ? "You can" : sender.getName() + " can") + " use /tpa again in "
                    + Durations.format(wait) + ".");
            return;
        }
        drop(request);
        Msg.ok(target, "Request accepted.");
        Msg.ok(sender, target.getName() + " accepted your request.");
        if (toTarget) {
            teleports.teleport(sender, target.getLocation(), "tpa", target.getName(), false, null);
        } else {
            // The sender's spot is checked: a /tpahere from midair over lava or a void hole must not drag the target along.
            teleports.teleport(target, sender.getLocation(), "tpa", sender.getName(), true, null);
        }
    }

    public void deny(Player target, String senderName) {
        TpaRegistry.Request request = pick(target, senderName);
        if (request == null) return;
        drop(request);
        Msg.info(target, "Request denied.");
        Player sender = Bukkit.getPlayer(request.from());
        if (sender != null) Msg.err(sender, target.getName() + " denied your teleport request.");
    }

    /** /tpcancel. Returns whether something was cancelled. */
    public boolean cancelOutgoing(Player sender, boolean tell) {
        TpaRegistry.Request request = registry.outgoing(sender.getUniqueId());
        if (request == null) {
            if (tell) Msg.err(sender, "You have no outgoing request.");
            return false;
        }
        drop(request);
        if (tell) Msg.ok(sender, "Request cancelled.");
        Player target = Bukkit.getPlayer(request.to());
        if (tell && target != null) Msg.info(target, sender.getName() + " cancelled their teleport request.");
        return true;
    }

    private void drop(TpaRegistry.Request request) {
        BukkitTask timer = timers.remove(request);
        if (timer != null) timer.cancel();
        registry.remove(request);
    }

    public void shutdown() {
        timers.values().forEach(BukkitTask::cancel);
        timers.clear();
        registry.clear();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        for (TpaRegistry.Request r : registry.removeAllFor(event.getPlayer().getUniqueId())) {
            BukkitTask timer = timers.remove(r);
            if (timer != null) timer.cancel();
        }
    }
}
