package com.mcserver.discordbot.commands.server;

import com.mcserver.discordbot.admin.AdminGuard;
import com.mcserver.discordbot.admin.ConfirmManager;
import com.mcserver.discordbot.admin.CountdownMath;
import com.mcserver.discordbot.admin.ServerBridge;
import com.mcserver.discordbot.admin.ServerControl;
import com.mcserver.discordbot.admin.Tier;
import com.mcserver.discordbot.bridge.ChatBridge;
import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.util.ArgsUtil;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;

import java.lang.management.ManagementFactory;
import java.util.Locale;

/** {@code !server <status|save|stop|restart|cancel|broadcast>}: the grouped command for running the server from Discord. */
public class ServerCommand implements BotCommand {

    private static final String BUSY = "The server didn't answer in time (is it lagging?). Try again in a moment.";

    private final AdminGuard guard;
    private final ServerBridge bridge;
    private final ServerControl control;
    private final ConfirmManager confirm;

    public ServerCommand(AdminGuard guard, ServerBridge bridge, ServerControl control, ConfirmManager confirm) {
        this.guard = guard;
        this.bridge = bridge;
        this.control = control;
        this.confirm = confirm;
    }

    @Override public String getName() { return "server"; }
    @Override public String getDescription() { return "Server status, save, stop, restart and broadcast"; }
    @Override public String getUsage() { return "!server <status|save|stop|restart|cancel|broadcast> [minutes|text]"; }
    @Override public String getExample() { return "!server restart 5"; }
    @Override public String getCategory() { return "Server"; }

    private record Snapshot(int online, int max, double[] tps, double mspt, int plugins, String mcVersion, boolean whitelist) { }

    @Override
    public void execute(CommandContext event, String[] args) {
        if (args.length == 0) {
            event.replyPrivate("Usage: `" + getUsage() + "`");
            return;
        }
        try {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "status" -> status(event);
                case "save" -> save(event);
                case "stop" -> shutdown(event, args, ServerControl.Kind.STOP);
                case "restart" -> shutdown(event, args, ServerControl.Kind.RESTART);
                case "cancel" -> cancel(event);
                case "broadcast" -> broadcast(event, args);
                default -> event.replyPrivate("Usage: `" + getUsage() + "`");
            }
        } catch (ServerBridge.ServerCallException e) {
            event.replyPrivate(BUSY);
        }
    }

    private void status(CommandContext event) {
        if (!guard.require(event, Tier.HELPER)) return;
        Snapshot s = bridge.callSyncBlocking(ServerCommand::snapshot);

        Runtime rt = Runtime.getRuntime();
        long usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
        long maxMb = rt.maxMemory() / (1024 * 1024);
        long uptimeSeconds = ManagementFactory.getRuntimeMXBean().getUptime() / 1000;

        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("🖥️ Server status")
                .addField("Players", s.online() + " / " + s.max(), true)
                .addField("Version", "Minecraft " + s.mcVersion(), true)
                .addField("Plugins", String.valueOf(s.plugins()), true)
                .addField("TPS (1m / 5m / 15m)", s.tps() == null ? "not available" : formatTps(s.tps()), true)
                .addField("Tick time", s.mspt() < 0 ? "not available" : String.format(Locale.US, "%.1f ms", s.mspt()), true)
                .addField("Whitelist", s.whitelist() ? "on" : "off", true)
                .addField("Memory", usedMb + " / " + maxMb + " MB", true)
                .addField("Uptime", CountdownMath.format(uptimeSeconds), true);
        String pending = control.describe();
        if (pending != null) embed.addField("⏳ Scheduled", pending, false);
        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }

    /** Main thread. Paper-only calls are isolated so an older/different build degrades to "not available". */
    private static Snapshot snapshot() {
        double[] tps = null;
        try {
            tps = Bukkit.getTPS();
        } catch (Throwable ignored) {
            // not a Paper build
        }
        double mspt = -1;
        try {
            mspt = Bukkit.getAverageTickTime();
        } catch (Throwable ignored) {
            // not a Paper build
        }
        String version = Bukkit.getBukkitVersion();
        int dash = version.indexOf('-');
        if (dash > 0) version = version.substring(0, dash);
        return new Snapshot(Bukkit.getOnlinePlayers().size(), Bukkit.getMaxPlayers(), tps, mspt,
                Bukkit.getPluginManager().getPlugins().length, version, Bukkit.hasWhitelist());
    }

    private static String formatTps(double[] tps) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < Math.min(3, tps.length); i++) {
            if (i > 0) out.append(" / ");
            out.append(String.format(Locale.US, "%.1f", Math.min(20.0, tps[i])));
        }
        return out.toString();
    }

    private void save(CommandContext event) {
        if (!guard.require(event, Tier.ADMIN)) return;
        bridge.callSyncBlocking(() -> {
            ServerControl.saveAll();
            return Boolean.TRUE;
        });
        guard.audit(event, guard.tierOf(event), "server.save", "");
        event.getChannel().sendMessage("💾 Saved all players and worlds.").queue();
    }

    private void shutdown(CommandContext event, String[] args, ServerControl.Kind kind) {
        if (!guard.require(event, Tier.ADMIN)) return;
        int minutes = 0;
        if (args.length > 1) {
            try {
                minutes = Integer.parseInt(args[1]);
            } catch (NumberFormatException e) {
                minutes = -1;
            }
            if (minutes < 0 || minutes > 60) {
                event.replyPrivate("Minutes must be a whole number from 0 to 60.");
                return;
            }
        }
        String already = control.describe();
        if (already != null) {
            event.replyPrivate("Already scheduled: **" + already + "**. Use `server cancel` first.");
            return;
        }

        boolean restart = kind == ServerControl.Kind.RESTART;
        String verb = restart ? "restart" : "stop";
        String when = minutes == 0 ? "in a few seconds" : "in " + minutes + " minute" + (minutes == 1 ? "" : "s");
        String note = restart ? "\nA restart only brings the server back if your host restarts the process after it exits; otherwise this is a plain stop." : "";
        Tier tier = guard.tierOf(event);
        final int seconds = minutes * 60;
        final int minutesFinal = minutes;

        confirm.ask(event, "⚠️ **" + (restart ? "Restart" : "Stop") + " the Minecraft server " + when + "?**" + note, () -> {
            if (!control.schedule(kind, seconds)) {
                event.replyPrivate("A shutdown is already scheduled. Use `server cancel` first.");
                return;
            }
            guard.audit(event, tier, "server." + verb, minutesFinal + " min");
            event.getChannel().sendMessage("🛑 Server " + verb + " scheduled " + when + ". Use `server cancel` to abort.").queue();
        });
    }

    private void cancel(CommandContext event) {
        if (!guard.require(event, Tier.ADMIN)) return;
        if (control.cancel()) {
            guard.audit(event, guard.tierOf(event), "server.cancel", "");
            event.getChannel().sendMessage("✅ Scheduled shutdown cancelled.").queue();
        } else {
            event.replyPrivate("Nothing is scheduled.");
        }
    }

    private void broadcast(CommandContext event, String[] args) {
        if (!guard.require(event, Tier.ADMIN)) return;
        String message = ChatBridge.sanitizeForMinecraft(ArgsUtil.joinFrom(args, 1), 256);
        if (message.isBlank()) {
            event.replyPrivate("Usage: `!server broadcast <text>`");
            return;
        }
        bridge.callSyncBlocking(() -> {
            Bukkit.getServer().sendMessage(Component.text("[Broadcast] ", NamedTextColor.GOLD)
                    .append(Component.text(message, NamedTextColor.WHITE)));
            return Boolean.TRUE;
        });
        guard.audit(event, guard.tierOf(event), "server.broadcast", message);
        event.getChannel().sendMessage("📢 Broadcast sent.").queue();
    }
}
