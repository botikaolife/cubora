package com.mcserver.discordbot.commands.server;

import com.mcserver.discordbot.admin.AdminGuard;
import com.mcserver.discordbot.admin.ServerBridge;
import com.mcserver.discordbot.admin.Tier;
import com.mcserver.discordbot.bridge.BridgeFormat;
import com.mcserver.discordbot.bridge.ChatBridge;
import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.util.ArgsUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.regex.Pattern;

/** {@code !mckick <name> [reason]}: kicks an online Minecraft player (the plain {@code kick} is for Discord members). */
public class McKickCommand implements BotCommand {

    /** The dot is what Floodgate puts in front of Bedrock names. */
    static final Pattern NAME = Pattern.compile("^(?:[A-Za-z0-9_]{3,16}|\\.[A-Za-z0-9_]{1,16})$");

    private final AdminGuard guard;
    private final ServerBridge bridge;

    public McKickCommand(AdminGuard guard, ServerBridge bridge) {
        this.guard = guard;
        this.bridge = bridge;
    }

    @Override public String getName() { return "mckick"; }
    @Override public String getDescription() { return "Kick a player from the Minecraft server"; }
    @Override public String getUsage() { return "!mckick <minecraft_name> [reason]"; }
    @Override public String getExample() { return "!mckick Steve_Builds Stop spamming"; }
    @Override public String getCategory() { return "Server"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        if (!guard.require(event, Tier.ADMIN)) return;
        if (args.length == 0 || !NAME.matcher(args[0]).matches()) {
            event.replyPrivate("Usage: `" + getUsage() + "`");
            return;
        }
        String name = args[0];
        String reason = ChatBridge.sanitizeForMinecraft(ArgsUtil.joinFrom(args, 1), 100);
        if (reason.isBlank()) reason = "Kicked by an operator.";
        final String finalReason = reason;

        boolean kicked;
        try {
            kicked = bridge.callSyncBlocking(() -> {
                Player target = Bukkit.getPlayerExact(name);
                if (target == null) return false;
                target.kick(Component.text(finalReason));
                return true;
            });
        } catch (ServerBridge.ServerCallException e) {
            event.replyPrivate("The server didn't answer in time (is it lagging?). Try again in a moment.");
            return;
        }
        if (!kicked) {
            event.replyPrivate("**" + BridgeFormat.escapeMarkdown(name) + "** isn't online.");
            return;
        }
        guard.audit(event, guard.tierOf(event), "mc.kick", name + " - " + finalReason);
        event.getChannel().sendMessage("👢 Kicked **" + BridgeFormat.escapeMarkdown(name) + "**.").queue();
    }
}
