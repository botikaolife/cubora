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
import org.bukkit.OfflinePlayer;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/** {@code !whitelist <add|remove|list|on|off> [name]}. {@code list} is helper tier; everything else is admin tier and audited. */
public class WhitelistCommand implements BotCommand {

    private static final Pattern NAME = Pattern.compile("^[A-Za-z0-9_]{3,16}$");
    private static final int MAX_LIST_CHARS = 3800;

    private final AdminGuard guard;
    private final ServerBridge bridge;
    private final LinkStore linkStore;

    public WhitelistCommand(AdminGuard guard, ServerBridge bridge, LinkStore linkStore) {
        this.guard = guard;
        this.bridge = bridge;
        this.linkStore = linkStore;
    }

    @Override public String getName() { return "whitelist"; }
    @Override public String getDescription() { return "Manage the Minecraft whitelist: add, remove, list, on, off"; }
    @Override public String getUsage() { return "!whitelist <add|remove|list|on|off> [minecraft_name]"; }
    @Override public String getExample() { return "!whitelist add Steve_Builds"; }
    @Override public String getCategory() { return "Server"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        if (args.length == 0) {
            event.replyPrivate("Usage: `" + getUsage() + "`");
            return;
        }
        try {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "list" -> list(event);
                case "on" -> toggle(event, true);
                case "off" -> toggle(event, false);
                case "add" -> edit(event, args, true);
                case "remove" -> edit(event, args, false);
                default -> event.replyPrivate("Usage: `" + getUsage() + "`");
            }
        } catch (ServerBridge.ServerCallException e) {
            event.replyPrivate("The server didn't answer in time (is it lagging?). Try again in a moment.");
        }
    }

    private void list(CommandContext event) {
        if (!guard.require(event, Tier.HELPER)) return;
        record Result(boolean enabled, List<String> names) { }
        Result result = bridge.callSyncBlocking(() -> {
            List<String> names = Bukkit.getWhitelistedPlayers().stream()
                    .map(OfflinePlayer::getName)
                    .filter(n -> n != null)
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .toList();
            return new Result(Bukkit.hasWhitelist(), names);
        });

        StringBuilder body = new StringBuilder();
        for (String name : result.names()) {
            String piece = BridgeFormat.escapeMarkdown(name);
            if (body.length() + piece.length() + 2 > MAX_LIST_CHARS) {
                body.append("…");
                break;
            }
            if (body.length() > 0) body.append(", ");
            body.append(piece);
        }
        event.getChannel().sendMessageEmbeds(EmbedUtil.base()
                .setTitle("📋 Whitelist (" + (result.enabled() ? "on" : "off") + ", " + result.names().size() + " players)")
                .setDescription(body.length() == 0 ? "Empty." : body.toString()).build()).queue();
    }

    private void toggle(CommandContext event, boolean on) {
        if (!guard.require(event, Tier.ADMIN)) return;
        bridge.callSyncBlocking(() -> {
            Bukkit.setWhitelist(on);
            return Boolean.TRUE;
        });
        guard.audit(event, guard.tierOf(event), "whitelist." + (on ? "on" : "off"), "");
        event.getChannel().sendMessage("📋 Whitelist is now **" + (on ? "on" : "off") + "**.").queue();
    }

    private void edit(CommandContext event, String[] args, boolean add) {
        if (!guard.require(event, Tier.ADMIN)) return;
        if (args.length < 2 || !NAME.matcher(args[1]).matches()) {
            event.replyPrivate("Give me a valid Minecraft name (3-16 letters, numbers or _): `" + getUsage() + "`");
            return;
        }
        String name = args[1];

        // Resolved here on the JDA thread: a never-seen name may need a profile lookup, which must not stall the server thread.
        UUID known = linkStore.getUuidByUsername(name);
        OfflinePlayer target = known != null ? Bukkit.getOfflinePlayer(known) : Bukkit.getOfflinePlayer(name);

        boolean changed = bridge.callSyncBlocking(() -> {
            if (target.isWhitelisted() == add) return false;
            target.setWhitelisted(add);
            return true;
        });

        String safe = BridgeFormat.escapeMarkdown(name);
        if (!changed) {
            event.replyPrivate("**" + safe + "** is " + (add ? "already on" : "not on") + " the whitelist.");
            return;
        }
        guard.audit(event, guard.tierOf(event), "whitelist." + (add ? "add" : "remove"), name);
        event.getChannel().sendMessage((add ? "✅ Added **" : "🗑️ Removed **") + safe + (add ? "** to" : "** from") + " the whitelist.").queue();
    }
}
