package com.mcserver.discordbot.game.chat;

import com.mcserver.discordbot.game.rank.Rank;
import com.mcserver.discordbot.game.rank.RankManager;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The {@code chat} module: one chat format with the player's rank ({@code chat.format}), {@code &} colours for players
 * with {@value #COLOUR}, and an optional local channel ({@code /channel local}) that only players within
 * {@code chat.local-radius} blocks in the same world hear; a message starting with {@code !} goes to everyone. The
 * listener is the module: switched off, chat looks like vanilla again.
 */
public final class ChatModule implements Listener, CommandExecutor, TabCompleter {

    public static final String COLOUR = "minecord.chat.colour";

    private final SettingsService settings;
    private final RankManager ranks;
    /** Fills in what other plugins offer. Only the owner's format goes through it, never a player's words. */
    private final java.util.function.BiFunction<Player, String, String> outsideText;
    private java.util.function.Function<UUID, String> clanTag = u -> "";
    private final Set<UUID> local = ConcurrentHashMap.newKeySet();

    public ChatModule(SettingsService settings, RankManager ranks, java.util.function.BiFunction<Player, String, String> outsideText) {
        this.outsideText = outsideText;
        this.settings = settings;
        this.ranks = ranks;
    }

    /** What {@code {clan}} shows for a player; read by the chat thread. */
    public void clanTag(java.util.function.Function<UUID, String> tag) {
        this.clanTag = tag;
    }

    public void clear() {
        local.clear();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        String text = PlainTextComponentSerializer.plainText().serialize(event.message());
        long radius = settings.getInt("chat.local-radius");
        if (radius > 0 && local.contains(player.getUniqueId())) {
            if (ChatFormat.shout(text)) {
                text = text.substring(1).strip();
                event.message(Component.text(text));
            } else {
                Location here = player.getLocation();
                double max = (double) radius * radius;
                event.viewers().removeIf(v -> v instanceof Player p && (p.getWorld() != here.getWorld()
                        || p.getLocation().distanceSquared(here) > max));
            }
        }
        boolean colours = settings.getBoolean("chat.colours") && player.hasPermission(COLOUR);
        String rank = rankName(player);
        String clan = clanTag.apply(player.getUniqueId());
        String format = outsideText.apply(player, settings.get("chat.format"));
        String world = player.getWorld().getName();
        String name = player.getDisplayName();
        boolean isLocal = radius > 0 && local.contains(player.getUniqueId()) && !ChatFormat.shout(
                PlainTextComponentSerializer.plainText().serialize(event.originalMessage()));
        event.renderer((source, displayName, message, viewer) -> {
            String line = ChatFormat.render(format, name, rank, clan, world,
                    PlainTextComponentSerializer.plainText().serialize(message), colours);
            return LegacyComponentSerializer.legacySection().deserialize((isLocal ? "\u00a78[L] " : "") + line);
        });
    }

    private String rankName(Player player) {
        try {
            Optional<Rank> rank = ranks.rankOf(player);
            return rank.map(Rank::display).orElse("");
        } catch (RuntimeException e) {
            return "";
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players chat in a channel.");
            return true;
        }
        if (settings.getInt("chat.local-radius") <= 0) {
            Msg.err(sender, "This server has no local chat (chat.local-radius is 0).");
            return true;
        }
        String want = args.length == 0 ? (local.contains(player.getUniqueId()) ? "global" : "local") : args[0].toLowerCase(Locale.ROOT);
        switch (want) {
            case "local", "l" -> {
                local.add(player.getUniqueId());
                Msg.ok(sender, "You now talk in local chat (" + settings.getInt("chat.local-radius") + " blocks). Start a message with ! to talk to everyone.");
            }
            case "global", "g" -> {
                local.remove(player.getUniqueId());
                Msg.ok(sender, "You now talk in global chat.");
            }
            default -> Msg.info(sender, "Usage: /channel [global|local]");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 ? List.of("global", "local").stream().filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList() : List.of();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        local.remove(event.getPlayer().getUniqueId());
    }
}
