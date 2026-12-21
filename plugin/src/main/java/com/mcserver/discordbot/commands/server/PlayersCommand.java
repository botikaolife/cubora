package com.mcserver.discordbot.commands.server;

import com.mcserver.discordbot.admin.AdminGuard;
import com.mcserver.discordbot.admin.ServerBridge;
import com.mcserver.discordbot.admin.Tier;
import com.mcserver.discordbot.bridge.BridgeFormat;
import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.linking.LinkStore;
import com.mcserver.discordbot.util.EmbedUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** {@code !players}: who is online right now, with ping and linked Discord account. */
public class PlayersCommand implements BotCommand {

    private static final int MAX_LINES = 40;

    private final AdminGuard guard;
    private final ServerBridge bridge;
    private final LinkStore linkStore;

    public PlayersCommand(AdminGuard guard, ServerBridge bridge, LinkStore linkStore) {
        this.guard = guard;
        this.bridge = bridge;
        this.linkStore = linkStore;
    }

    @Override public String getName() { return "players"; }
    @Override public String getDescription() { return "Who is online on the Minecraft server (with ping and linked Discord account)"; }
    @Override public String getUsage() { return "!players"; }
    @Override public String getCategory() { return "Server"; }

    private record Online(UUID uuid, String name, int ping) { }

    @Override
    public void execute(CommandContext event, String[] args) {
        if (!guard.require(event, Tier.HELPER)) return;

        List<Online> online;
        int max;
        try {
            record Result(List<Online> players, int max) { }
            Result result = bridge.callSyncBlocking(() -> {
                List<Online> list = new ArrayList<>();
                for (Player p : Bukkit.getOnlinePlayers()) {
                    list.add(new Online(p.getUniqueId(), p.getName(), p.getPing()));
                }
                return new Result(list, Bukkit.getMaxPlayers());
            });
            online = result.players();
            max = result.max();
        } catch (ServerBridge.ServerCallException e) {
            event.replyPrivate("The server didn't answer in time (is it lagging?). Try again in a moment.");
            return;
        }

        online.sort(Comparator.comparing(o -> o.name().toLowerCase()));
        if (online.isEmpty()) {
            event.getChannel().sendMessageEmbeds(EmbedUtil.base()
                    .setTitle("👥 Online players (0/" + max + ")")
                    .setDescription("Nobody online 😴").build()).queue();
            return;
        }

        StringBuilder lines = new StringBuilder();
        int shown = 0;
        for (Online p : online) {
            if (shown++ >= MAX_LINES) break;
            String discordId = linkStore.getDiscordId(p.uuid());
            lines.append("• **").append(BridgeFormat.escapeMarkdown(p.name())).append("** · ")
                    .append(p.ping()).append(" ms")
                    .append(discordId != null ? " · <@" + discordId + ">" : "")
                    .append('\n');
        }
        if (online.size() > MAX_LINES) lines.append("…and ").append(online.size() - MAX_LINES).append(" more");

        event.getChannel().sendMessageEmbeds(EmbedUtil.base()
                .setTitle("👥 Online players (" + online.size() + "/" + max + ")")
                .setDescription(lines.toString()).build()).queue();
    }
}
