package com.mcserver.discordbot.commands.server;

import com.mcserver.discordbot.admin.AdminGuard;
import com.mcserver.discordbot.admin.ServerBridge;
import com.mcserver.discordbot.admin.Tier;
import com.mcserver.discordbot.bridge.BridgeFormat;
import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.linking.LinkStore;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.User;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;

/**
 * {@code !playerinfo [@user | name]}: UUID, first/last seen, status and linked Discord.
 * Never shows IP addresses or coordinates. Lookups never hit Mojang: only the live server and the plugin's own tables.
 */
public class PlayerInfoCommand implements BotCommand {

    private final AdminGuard guard;
    private final ServerBridge bridge;
    private final LinkStore linkStore;

    public PlayerInfoCommand(AdminGuard guard, ServerBridge bridge, LinkStore linkStore) {
        this.guard = guard;
        this.bridge = bridge;
        this.linkStore = linkStore;
    }

    @Override public String getName() { return "playerinfo"; }
    @Override public String getDescription() { return "Look up a Minecraft player: status, first/last seen, playtime, linked Discord"; }
    @Override public String getUsage() { return "!playerinfo [@user | minecraft_name]"; }
    @Override public String getExample() { return "!playerinfo Steve_Builds"; }
    @Override public String getCategory() { return "Server"; }

    private record Info(UUID uuid, String name, boolean online, long firstPlayed, long lastPlayed, boolean banned,
                        boolean whitelisted, String gameMode, int health, int ping, long playtimeTicks, String world) { }

    @Override
    public void execute(CommandContext event, String[] args) {
        if (!guard.require(event, Tier.HELPER)) return;

        UUID linkedUuid = null;
        String nameArg = null;
        List<User> mentioned = event.getMentionedUsers();
        if (!mentioned.isEmpty()) {
            linkedUuid = linkStore.getUuidByDiscordId(mentioned.get(0).getId());
            if (linkedUuid == null) {
                event.replyPrivate("<@" + mentioned.get(0).getId() + "> isn't linked to a Minecraft account.");
                return;
            }
        } else if (args.length > 0) {
            nameArg = args[0];
            if (nameArg.length() > 16) {
                event.replyPrivate("No known player named `" + nameArg.substring(0, 16) + "…`.");
                return;
            }
            linkedUuid = linkStore.getUuidByUsername(nameArg);
        } else {
            linkedUuid = linkStore.getUuidByDiscordId(event.getAuthor().getId());
            if (linkedUuid == null) {
                event.replyPrivate("Give me a Minecraft name or mention a linked user: `" + getUsage() + "`");
                return;
            }
        }

        final UUID knownUuid = linkedUuid;
        final String exactName = nameArg;
        Info info;
        try {
            info = bridge.callSyncBlocking(() -> {
                Player online = knownUuid != null ? Bukkit.getPlayer(knownUuid)
                        : (exactName != null ? Bukkit.getPlayerExact(exactName) : null);
                UUID id = online != null ? online.getUniqueId() : knownUuid;
                if (id == null) return null;

                OfflinePlayer op = Bukkit.getOfflinePlayer(id); // by UUID: no network lookup
                String name = op.getName();
                if (online != null) {
                    long ticks = 0;
                    try {
                        ticks = online.getStatistic(Statistic.PLAY_ONE_MINUTE);
                    } catch (RuntimeException ignored) {
                        // statistic unavailable: show 0
                    }
                    return new Info(id, name == null ? online.getName() : name, true, op.getFirstPlayed(), System.currentTimeMillis(),
                            op.isBanned(), op.isWhitelisted(), online.getGameMode().name(),
                            (int) Math.round(online.getHealth()), online.getPing(), ticks, online.getWorld().getName());
                }
                return new Info(id, name, false, op.getFirstPlayed(), op.getLastPlayed(), op.isBanned(), op.isWhitelisted(),
                        null, -1, -1, -1, null);
            });
        } catch (ServerBridge.ServerCallException e) {
            event.replyPrivate("The server didn't answer in time (is it lagging?). Try again in a moment.");
            return;
        }

        if (info == null) {
            event.replyPrivate("I don't know any player named `" + nameArg + "`. They need to have joined once while the plugin was running.");
            return;
        }

        String name = info.name() != null ? info.name() : linkStore.getUsername(info.uuid());
        if (name == null) name = "Unknown";
        String discordId = linkStore.getDiscordId(info.uuid());

        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("🧑 " + BridgeFormat.escapeMarkdown(name))
                .setThumbnail(com.mcserver.discordbot.linking.SkinRender.avatar(info.uuid(), "Unknown".equals(name) ? null : name, 128))
                .addField("Status", info.online() ? "🟢 Online" : "⚫ Offline", true)
                .addField("Discord", discordId != null ? "<@" + discordId + ">" : "not linked", true)
                .addField("UUID", "`" + info.uuid() + "`", false)
                .addField("First joined", info.firstPlayed() > 0 ? stamp(info.firstPlayed()) : "never (on this server)", true)
                .addField("Last seen", info.online() ? "right now" : info.lastPlayed() > 0 ? stamp(info.lastPlayed()) : "never", true)
                .addField("Whitelisted", info.whitelisted() ? "✅" : "❌", true)
                .addField("Banned", info.banned() ? "✅" : "❌", true);

        if (info.online()) {
            long minutes = info.playtimeTicks() / 20 / 60;
            embed.addField("Mode", info.gameMode().toLowerCase(), true)
                    .addField("Health", info.health() + " ❤", true)
                    .addField("Ping", info.ping() + " ms", true)
                    .addField("Playtime", (minutes / 60) + "h " + (minutes % 60) + "m", true)
                    .addField("World", info.world(), true);
        }
        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }

    /** Discord renders these in each reader's own timezone. */
    private static String stamp(long epochMillis) {
        long seconds = epochMillis / 1000;
        return "<t:" + seconds + ":f> (<t:" + seconds + ":R>)";
    }
}
