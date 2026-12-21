package com.mcserver.discordbot.commands.server;

import com.mcserver.discordbot.admin.AdminGuard;
import com.mcserver.discordbot.admin.ConfirmManager;
import com.mcserver.discordbot.admin.ServerBridge;
import com.mcserver.discordbot.admin.Tier;
import com.mcserver.discordbot.bridge.BridgeFormat;
import com.mcserver.discordbot.bridge.ChatBridge;
import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.linking.LinkStore;
import com.mcserver.discordbot.util.ArgsUtil;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

import java.util.UUID;

/**
 * {@code !mcban <name> [reason]} (with confirm button). Runs the server's own {@code ban} command through the
 * console, which behaves the same on every server version, then checks whether the ban really landed.
 * The name is validated against a strict pattern, so nothing but a plain name can reach the console line.
 */
public class McBanCommand implements BotCommand {

    private final AdminGuard guard;
    private final ServerBridge bridge;
    private final LinkStore linkStore;
    private final ConfirmManager confirm;

    public McBanCommand(AdminGuard guard, ServerBridge bridge, LinkStore linkStore, ConfirmManager confirm) {
        this.guard = guard;
        this.bridge = bridge;
        this.linkStore = linkStore;
        this.confirm = confirm;
    }

    @Override public String getName() { return "mcban"; }
    @Override public String getDescription() { return "Ban a player from the Minecraft server"; }
    @Override public String getUsage() { return "!mcban <minecraft_name> [reason]"; }
    @Override public String getExample() { return "!mcban Steve_Builds Griefing spawn"; }
    @Override public String getCategory() { return "Server"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        if (!guard.require(event, Tier.ADMIN)) return;
        if (args.length == 0 || !McKickCommand.NAME.matcher(args[0]).matches()) {
            event.replyPrivate("Usage: `" + getUsage() + "`");
            return;
        }
        String name = args[0];
        String reason = ChatBridge.sanitizeForMinecraft(ArgsUtil.joinFrom(args, 1), 100).replace('`', '\'');
        if (reason.isBlank()) reason = "Banned by an operator.";
        final String finalReason = reason;

        // Resolved on the JDA thread (a never-seen name may need a profile lookup).
        UUID known = linkStore.getUuidByUsername(name);
        OfflinePlayer target = known != null ? Bukkit.getOfflinePlayer(known) : Bukkit.getOfflinePlayer(name);
        Tier tier = guard.tierOf(event);
        String safe = BridgeFormat.escapeMarkdown(name);

        try {
            if (bridge.callSyncBlocking(target::isBanned)) {
                event.replyPrivate("**" + safe + "** is already banned.");
                return;
            }
        } catch (ServerBridge.ServerCallException e) {
            event.replyPrivate("The server didn't answer in time (is it lagging?). Try again in a moment.");
            return;
        }

        confirm.ask(event, "⚠️ **Ban " + safe + " from the Minecraft server?**\nReason: `" + finalReason + "`", () -> {
            boolean banned;
            try {
                banned = bridge.callSyncBlocking(() -> {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "ban " + name + " " + finalReason);
                    return target.isBanned();
                });
            } catch (ServerBridge.ServerCallException e) {
                event.replyPrivate("The server didn't answer in time - check with `!mcbanlist` whether the ban landed.");
                return;
            }
            if (!banned) {
                event.replyPrivate("The server refused the ban (it may not know a player called **" + safe + "**).");
                return;
            }
            guard.audit(event, tier, "mc.ban", name + " - " + finalReason);
            event.getChannel().sendMessage("🔨 Banned **" + safe + "**.").queue();
        });
    }
}
