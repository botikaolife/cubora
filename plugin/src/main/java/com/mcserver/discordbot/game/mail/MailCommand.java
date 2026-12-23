package com.mcserver.discordbot.game.mail;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.social.SocialRules;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The {@code mail} module: {@code /mail send <player> <text>}, {@code /mail read}, {@code /mail clear}. Mail reaches
 * players who are offline; on join they are told how many are unread. Inboxes are capped by {@code mail.max-inbox}
 * and mail older than {@code mail.expiry-days} is removed when the module starts. The listener is the module.
 */
public final class MailCommand implements CommandExecutor, TabCompleter, Listener {

    private final Plugin plugin;
    private final Database db;
    private final SettingsService settings;
    private final MailStore store;
    private final PlayerDirectory directory;

    public MailCommand(Plugin plugin, Database db, SettingsService settings, MailStore store, PlayerDirectory directory) {
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        this.store = store;
        this.directory = directory;
    }

    /** Module start: prune old mail. */
    public void start() {
        long cutoff = Instant.now().getEpochSecond() - settings.getInt("mail.expiry-days") * 86_400L;
        db.async(() -> {
            int removed = store.prune(cutoff);
            if (removed > 0) plugin.getLogger().info("Mail: removed " + removed + " message(s) older than the expiry.");
        });
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "read" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "send" -> send(sender, args);
            case "read" -> read(sender);
            case "clear" -> clear(sender);
            default -> Msg.info(sender, "Usage: /mail send <player> <text> | /mail read | /mail clear");
        }
        return true;
    }

    private void send(CommandSender sender, String[] args) {
        if (!sender.hasPermission("minecord.mail.send")) {
            Msg.err(sender, "You don't have permission to send mail.");
            return;
        }
        String body = SocialRules.message(args, 2);
        if (args.length < 3 || body == null) {
            Msg.info(sender, "Usage: /mail send <player> <text>");
            return;
        }
        UUID from = sender instanceof Player p ? p.getUniqueId() : null;
        String fromName = sender instanceof Player p ? p.getName() : "Console";
        int max = (int) settings.getInt("mail.max-inbox");
        long now = Instant.now().getEpochSecond();
        Tasks.db(plugin, db, () -> {
            PlayerDirectory.Known to = directory.find(args[1]);
            if (to == null) return "unknown";
            if (store.count(to.uuid()) >= max) return "full:" + to.name();
            store.send(to.uuid(), from, fromName, body, now);
            return "ok:" + to.name() + ":" + to.uuid();
        }, result -> {
            if (result == null) Msg.err(sender, "Could not send the mail. See the console.");
            else if (result.equals("unknown")) Msg.err(sender, "No player called " + args[1] + " has been here.");
            else if (result.startsWith("full:")) Msg.err(sender, result.substring(5) + "'s mailbox is full.");
            else {
                String[] parts = result.split(":", 3);
                Msg.ok(sender, "Mail sent to " + parts[1] + ".");
                Player online = Bukkit.getPlayer(UUID.fromString(parts[2]));
                if (online != null) Msg.info(online, "You have new mail from " + fromName + ". Read it with /mail read.");
            }
        });
    }

    private void read(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players have a mailbox.");
            return;
        }
        long now = Instant.now().getEpochSecond();
        Tasks.db(plugin, db, () -> store.readAll(player.getUniqueId(), now), mail -> {
            if (mail == null) {
                Msg.err(sender, "Could not read your mail. See the console.");
                return;
            }
            if (mail.isEmpty()) {
                Msg.info(sender, "Your mailbox is empty.");
                return;
            }
            Msg.info(sender, "Your mail (" + mail.size() + "):");
            for (MailStore.Mail m : mail) {
                Msg.raw(sender, (m.readAt() == null ? "\u00a7e* " : "\u00a78- ") + "\u00a77" + Durations.format(Math.max(0, now - m.createdAt()))
                        + " ago \u00a7b" + m.fromName() + "\u00a77: \u00a7f" + m.body());
            }
            Msg.info(sender, "/mail clear removes the mail you have read.");
        });
    }

    private void clear(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players have a mailbox.");
            return;
        }
        Tasks.db(plugin, db, () -> store.clearRead(player.getUniqueId()), n -> {
            if (n == null) Msg.err(sender, "Could not clear your mail. See the console.");
            else Msg.ok(sender, "Removed " + n + " read message" + (n == 1 ? "" : "s") + ".");
        });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Tasks.db(plugin, db, () -> store.unread(player.getUniqueId()), n -> {
            if (n != null && n > 0 && player.isOnline()) {
                Msg.info(player, "You have " + n + " unread mail. Read it with /mail read.");
            }
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return List.of("send", "read", "clear").stream().filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("send")) {
            return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                    .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        }
        return List.of();
    }
}
