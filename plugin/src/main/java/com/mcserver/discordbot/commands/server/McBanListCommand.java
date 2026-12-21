package com.mcserver.discordbot.commands.server;

import com.mcserver.discordbot.admin.AdminGuard;
import com.mcserver.discordbot.admin.ServerBridge;
import com.mcserver.discordbot.admin.Tier;
import com.mcserver.discordbot.bridge.BridgeFormat;
import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.util.EmbedUtil;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

import java.util.List;

/** {@code !mcbanlist}: names on the Minecraft ban list (names only; no IPs). */
public class McBanListCommand implements BotCommand {

    private static final int MAX_CHARS = 3800;

    private final AdminGuard guard;
    private final ServerBridge bridge;

    public McBanListCommand(AdminGuard guard, ServerBridge bridge) {
        this.guard = guard;
        this.bridge = bridge;
    }

    @Override public String getName() { return "mcbanlist"; }
    @Override public String getDescription() { return "List players banned from the Minecraft server"; }
    @Override public String getUsage() { return "!mcbanlist"; }
    @Override public String getCategory() { return "Server"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        if (!guard.require(event, Tier.HELPER)) return;
        List<String> names;
        try {
            names = bridge.callSyncBlocking(() -> Bukkit.getBannedPlayers().stream()
                    .map(OfflinePlayer::getName)
                    .filter(n -> n != null)
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .toList());
        } catch (ServerBridge.ServerCallException e) {
            event.replyPrivate("The server didn't answer in time (is it lagging?). Try again in a moment.");
            return;
        }
        StringBuilder body = new StringBuilder();
        for (String name : names) {
            String piece = BridgeFormat.escapeMarkdown(name);
            if (body.length() + piece.length() + 2 > MAX_CHARS) {
                body.append("…");
                break;
            }
            if (body.length() > 0) body.append(", ");
            body.append(piece);
        }
        event.getChannel().sendMessageEmbeds(EmbedUtil.base()
                .setTitle("🔨 Minecraft bans (" + names.size() + ")")
                .setDescription(body.length() == 0 ? "Nobody is banned." : body.toString()).build()).queue();
    }
}
