package com.mcserver.discordbot.commands.server;

import com.mcserver.discordbot.admin.AdminGuard;
import com.mcserver.discordbot.admin.ServerBridge;
import com.mcserver.discordbot.admin.Tier;
import com.mcserver.discordbot.bridge.BridgeFormat;
import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.linking.LinkStore;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

import java.util.UUID;

/** {@code !mcunban <name>}: lifts a Minecraft ban via the server's own {@code pardon}. */
public class McUnbanCommand implements BotCommand {

    private final AdminGuard guard;
    private final ServerBridge bridge;
    private final LinkStore linkStore;

    public McUnbanCommand(AdminGuard guard, ServerBridge bridge, LinkStore linkStore) {
        this.guard = guard;
        this.bridge = bridge;
        this.linkStore = linkStore;
    }

    @Override public String getName() { return "mcunban"; }
    @Override public String getDescription() { return "Unban a player from the Minecraft server"; }
    @Override public String getUsage() { return "!mcunban <minecraft_name>"; }
    @Override public String getExample() { return "!mcunban Steve_Builds"; }
    @Override public String getCategory() { return "Server"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        if (!guard.require(event, Tier.ADMIN)) return;
        if (args.length == 0 || !McKickCommand.NAME.matcher(args[0]).matches()) {
            event.replyPrivate("Usage: `" + getUsage() + "`");
            return;
        }
        String name = args[0];
        UUID known = linkStore.getUuidByUsername(name);
        OfflinePlayer target = known != null ? Bukkit.getOfflinePlayer(known) : Bukkit.getOfflinePlayer(name);
        String safe = BridgeFormat.escapeMarkdown(name);

        boolean lifted;
        try {
            lifted = bridge.callSyncBlocking(() -> {
                if (!target.isBanned()) return false;
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "pardon " + name);
                return !target.isBanned();
            });
        } catch (ServerBridge.ServerCallException e) {
            event.replyPrivate("The server didn't answer in time (is it lagging?). Try again in a moment.");
            return;
        }
        if (!lifted) {
            event.replyPrivate("**" + safe + "** isn't banned (or the unban didn't go through).");
            return;
        }
        guard.audit(event, guard.tierOf(event), "mc.unban", name);
        event.getChannel().sendMessage("✅ Unbanned **" + safe + "**.").queue();
    }
}
