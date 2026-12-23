package com.mcserver.discordbot.game.ops;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.function.Consumer;

/**
 * Where health, backups, security and join protection send what staff should know: to staff who are online, to the
 * Discord alert channel and into the list. It only tells people; nothing is done to a player because of a signal.
 */
public final class OpsAlerts {

    public static final String SEE = "minecord.ops.alerts";
    private static final long DAY = 86_400;

    /** @param review someone has to say that they looked at it */
    public enum Kind {
        LAG("Lag", false), MEMORY("Memory", false), DISK("Disk", false), FREEZE("Server hangs", false), CRASH("Crash", false),
        MODERATION("Many punishments", false), ACTIVITY("Players", false), BACKUP("Backup", false), PRIVACY("Personal data", false),
        ACCESS("Staff access", true), BURST("Busy staff member", true), REPORTS("Many reports", true), MONEY("Money given", true),
        ADDRESS("Shared address", true), RAID("Join flood", true), WAVE("Message wave", true);

        public final String label;
        final boolean review;

        Kind(String label, boolean review) {
            this.label = label;
            this.review = review;
        }

        public static String label(String name) {
            try {
                return valueOf(name).label;
            } catch (IllegalArgumentException e) {
                return name;
            }
        }
    }

    private final Plugin plugin;
    private final Database db;
    private final OpsStore store;
    private volatile Consumer<OpsStore.Signal> discord;

    OpsAlerts(Plugin plugin, Database db, OpsStore store) {
        this.plugin = plugin;
        this.db = db;
        this.store = store;
    }

    /** Where Discord gets them; null while that module is off. */
    public void discord(Consumer<OpsStore.Signal> to) {
        this.discord = to;
    }

    /** From any thread. {@code subject} is what it is about, so the same thing does not come twice. */
    void raise(Kind kind, String subject, String text) {
        raise(kind, subject, text, kind.review ? DAY : 0);
    }

    void raise(Kind kind, String subject, String text, long quiet) {
        long now = Instant.now().getEpochSecond();
        db.async(() -> {
            OpsStore.Signal s = store.raise(kind.name(), subject, text, kind.review, quiet, now);
            if (s == null) return;
            plugin.getLogger().warning(kind.label + ": " + text);
            Consumer<OpsStore.Signal> to = discord;
            if (to != null) to.accept(s);
            Tasks.sync(plugin, () -> {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (p.hasPermission(SEE)) Msg.raw(p, "§8[§c" + kind.label + "§8] §f" + text + (kind.review ? " §7(/security signals)" : ""));
                }
            });
        });
    }

    /** Good news about something that was raised before: only told, not stored. */
    void better(Kind kind, String text) {
        plugin.getLogger().info(kind.label + ": " + text);
        Consumer<OpsStore.Signal> to = discord;
        if (to != null) to.accept(new OpsStore.Signal(0, kind.name(), "", text, "NOTE", "", "", Instant.now().getEpochSecond()));
        Tasks.sync(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) if (p.hasPermission(SEE)) Msg.raw(p, "§8[§a" + kind.label + "§8] §f" + text);
        });
    }
}
