package com.mcserver.discordbot.game.mod;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.social.SocialRules;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The {@code appeals} module, which needs {@code moderation}: players use {@code /appeal <case> <text>} against their own
 * mute, warning, ban or kick (case numbers come from {@code /modhistory} and ban messages); staff use
 * {@code /appeals [list] | accept <id> [note] | deny <id> [note]}. Accepting lifts the punishment. Decisions are
 * audited; appeals are never deleted.
 */
public final class AppealCommands implements CommandExecutor, TabCompleter {

    public static final String REVIEW = "minecord.appeals.review";

    private final Plugin plugin;
    private final Database db;
    private final AppealStore store;
    private final ModService mod;
    private final SanctionStore sanctions;
    private final AuditLog audit;

    public AppealCommands(Plugin plugin, Database db, AppealStore store, ModService mod, SanctionStore sanctions, AuditLog audit) {
        this.plugin = plugin;
        this.db = db;
        this.store = store;
        this.mod = mod;
        this.sanctions = sanctions;
        this.audit = audit;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("appeal")) appeal(sender, args);
        else review(sender, args);
        return true;
    }

    private void appeal(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can appeal.");
            return;
        }
        AppealStore.CaseRef ref = args.length > 0 ? AppealStore.parse(args[0]) : null;
        String text = SocialRules.message(args, 1);
        if (ref == null || text == null) {
            Msg.info(sender, "Usage: /appeal <case> <why it should be lifted>  (case: the number from /modhistory, e.g. 12 or B12)");
            return;
        }
        UUID id = player.getUniqueId();
        long now = Instant.now().getEpochSecond();
        Tasks.db(plugin, db, () -> {
            boolean mine = ref.sanction()
                    ? sanctionOwnedBy(ref.id(), id)
                    : mod.history(id).stream().anyMatch(p -> p.id() == ref.id());
            if (!mine) return "That case is not on your record.";
            if (store.hasOpen(id, ref.text())) return "You already appealed that case; staff will answer.";
            store.add(id, player.getName(), ref.text(), text, now);
            return null;
        }, error -> {
            if (error != null) {
                Msg.err(sender, error);
                return;
            }
            Msg.ok(sender, "Your appeal for case " + ref.text() + " was sent to staff.");
            for (Player staff : Bukkit.getOnlinePlayers()) {
                if (staff.hasPermission(REVIEW)) Msg.info(staff, player.getName() + " appealed case " + ref.text() + ". /appeals");
            }
        });
    }

    private boolean sanctionOwnedBy(long id, UUID player) {
        Sanction s = sanctions.get(id);
        return s != null && s.target().equals(player);
    }

    private void review(CommandSender sender, String[] args) {
        if (!sender.hasPermission(REVIEW)) {
            Msg.err(sender, "You don't have permission.");
            return;
        }
        String sub = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("list")) {
            Tasks.db(plugin, db, store::open, rows -> {
                if (rows == null) Msg.err(sender, "Could not read appeals. See the console.");
                else if (rows.isEmpty()) Msg.info(sender, "No open appeals.");
                else {
                    long now = Instant.now().getEpochSecond();
                    Msg.info(sender, "Open appeals:");
                    for (AppealStore.Appeal a : rows) {
                        Msg.raw(sender, "\u00a7e#" + a.id() + " \u00a7f" + a.playerName() + " \u00a77case " + a.caseRef() + ", "
                                + Durations.format(now - a.createdAt()) + " ago: \u00a7f" + a.body());
                    }
                    Msg.info(sender, "/appeals accept <id> [note] lifts the punishment; /appeals deny <id> [note] keeps it.");
                }
            });
            return;
        }
        if ((!sub.equals("accept") && !sub.equals("deny")) || args.length < 2 || !args[1].matches("\\d{1,12}")) {
            Msg.info(sender, "Usage: /appeals [list] | accept <id> [note] | deny <id> [note]");
            return;
        }
        boolean accept = sub.equals("accept");
        long appealId = Long.parseLong(args[1]);
        String note = SocialRules.message(args, 2);
        String by = sender.getName();
        long now = Instant.now().getEpochSecond();
        Tasks.db(plugin, db, () -> {
            AppealStore.Appeal appeal = store.get(appealId);
            if (appeal == null || !"OPEN".equals(appeal.status())) return null;
            if (!store.decide(appealId, accept, by, note, now)) return null;
            if (accept) {
                AppealStore.CaseRef ref = AppealStore.parse(appeal.caseRef());
                if (ref != null && ref.sanction()) sanctions.revoke(ref.id(), now, by);
                else if (ref != null) mod.revoke(ref.id(), by);
            }
            return appeal;
        }, appeal -> {
            if (appeal == null) {
                Msg.err(sender, "Appeal #" + appealId + " is not open.");
                return;
            }
            audit.record(by, accept ? "appeal-accept" : "appeal-deny", appeal.playerName(), appeal.caseRef() + (note == null ? "" : " - " + note));
            Msg.ok(sender, "Appeal #" + appealId + (accept ? " accepted; case " + appeal.caseRef() + " was lifted." : " denied."));
            Player p = Bukkit.getPlayer(appeal.player());
            if (p != null) Msg.info(p, "Your appeal for case " + appeal.caseRef() + " was " + (accept ? "accepted" : "denied")
                    + (note == null ? "." : ": " + note));
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (command.getName().equalsIgnoreCase("appeals") && args.length == 1) {
            return List.of("list", "accept", "deny").stream().filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        }
        return List.of();
    }
}
