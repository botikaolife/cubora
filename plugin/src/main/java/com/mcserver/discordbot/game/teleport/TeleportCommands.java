package com.mcserver.discordbot.game.teleport;

import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** /tpa /tpahere /tpaccept /tpdeny /tpcancel /back /rtp (/wild). */
public final class TeleportCommands implements CommandExecutor, TabCompleter {

    private final GameConfig config;
    private final TeleportService teleports;
    private final TpaService tpa;
    private final RtpService rtp;

    public TeleportCommands(GameConfig config, TeleportService teleports, TpaService tpa, RtpService rtp) {
        this.config = config;
        this.teleports = teleports;
        this.tpa = tpa;
        this.rtp = rtp;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can teleport.");
            return true;
        }
        String name = command.getName().toLowerCase(Locale.ROOT);
        boolean tpaFamily = List.of("tpa", "tpahere", "tpaccept", "tpdeny", "tpcancel").contains(name);
        if (tpaFamily && !config.tpaEnabled()) {
            Msg.err(player, "Teleport requests are turned off on this server.");
            return true;
        }
        switch (name) {
            case "tpa", "tpahere" -> {
                if (args.length == 0) {
                    Msg.err(player, "Usage: /" + name + " <player>");
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[0]);
                if (target == null) {
                    Msg.err(player, args[0] + " is not online.");
                    return true;
                }
                tpa.send(player, target, name.equals("tpa") ? TpaRegistry.Type.TPA : TpaRegistry.Type.TPAHERE);
            }
            case "tpaccept" -> tpa.accept(player, args.length > 0 ? args[0] : null);
            case "tpdeny" -> tpa.deny(player, args.length > 0 ? args[0] : null);
            case "tpcancel" -> {
                boolean request = tpa.cancelOutgoing(player, false);
                boolean waiting = teleports.cancel(player, null);
                if (request || waiting) Msg.ok(player, request && waiting ? "Request and pending teleport cancelled."
                        : request ? "Request cancelled." : "Pending teleport cancelled.");
                else Msg.err(player, "You have nothing to cancel.");
            }
            case "back" -> {
                Location back = teleports.lastLocation(player.getUniqueId());
                if (back == null) {
                    Msg.err(player, "You have nowhere to go back to.");
                    return true;
                }
                teleports.teleport(player, back, "back", "your previous location", true, null);
            }
            case "rtp" -> {
                if (!config.rtpEnabled()) {
                    Msg.err(player, "Random teleport is turned off on this server.");
                    return true;
                }
                rtp.start(player);
            }
            default -> { return false; }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        if (args.length != 1 || !List.of("tpa", "tpahere", "tpaccept", "tpdeny").contains(name)) return List.of();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (sender instanceof Player self && self.getUniqueId().equals(p.getUniqueId())) continue;
            if (p.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(p.getName());
        }
        return out;
    }
}
