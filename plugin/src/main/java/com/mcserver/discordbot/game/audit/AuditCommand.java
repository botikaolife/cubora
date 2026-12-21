package com.mcserver.discordbot.game.audit;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.Plugin;

import java.time.Instant;

/** {@code /audit [player]}: the newest staff actions, all of them or those by or against one name. */
public final class AuditCommand implements CommandExecutor {

    public static final String PERMISSION = "minecord.audit";

    private final Plugin plugin;
    private final Database db;
    private final AuditLog audit;

    public AuditCommand(Plugin plugin, Database db, AuditLog audit) {
        this.plugin = plugin;
        this.db = db;
        this.audit = audit;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERMISSION)) {
            Msg.err(sender, "You don't have permission.");
            return true;
        }
        String target = args.length > 0 ? args[0] : null;
        Tasks.db(plugin, db, () -> audit.recent(target, 15), rows -> {
            if (rows == null) {
                Msg.err(sender, "Could not read the audit trail. See the console.");
                return;
            }
            if (rows.isEmpty()) {
                Msg.info(sender, target == null ? "The audit trail is empty." : "Nothing recorded for " + target + ".");
                return;
            }
            long now = Instant.now().getEpochSecond();
            Msg.info(sender, "Audit trail" + (target == null ? "" : " for " + target) + " (newest first):");
            for (AuditLog.Entry e : rows) {
                Msg.raw(sender, "§8#" + e.id() + " §7" + Durations.format(Math.max(0, now - e.createdAt())) + " ago §e" + e.actor()
                        + " §f" + e.action() + (e.target().isEmpty() ? "" : " §e" + e.target()) + (e.detail().isEmpty() ? "" : " §7- " + e.detail()));
            }
        });
        return true;
    }
}
