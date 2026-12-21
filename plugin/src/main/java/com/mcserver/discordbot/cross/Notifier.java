package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.bridge.BridgeFormat;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.guild.events.EventStore;
import net.dv8tion.jda.api.JDA;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Turns new rows in the Minecraft tables into private messages for linked players who asked for them. Runs on the
 * community timer thread every 30 seconds: first it queues what is new, then it sends what is due.
 */
public final class Notifier {

    private static final int USERS_PER_RUN = 20;
    private static final int MESSAGES_PER_DM = 10;

    /** {@code uuid} is who to tell; {@code cursor} is the position to continue after. */
    private record News(long cursor, long at, String uuid, String body, String dedupe) { }

    private interface Mapper {
        News map(ResultSet r) throws SQLException;
    }

    private final CrossContext ctx;
    private final NotifyStore store;
    private final Cursors cursors;
    private final EventStore events;

    public Notifier(CrossContext ctx, NotifyStore store, Cursors cursors) {
        this.ctx = ctx;
        this.store = store;
        this.cursors = cursors;
        this.events = new EventStore(ctx.db);
    }

    public void tick() {
        if (ctx.connected() == null) return;
        long now = CrossContext.now();
        Set<UUID> online = ctx.bridge.callSyncBlocking(() -> {
            Set<UUID> ids = new HashSet<>();
            for (Player p : Bukkit.getOnlinePlayers()) ids.add(p.getUniqueId());
            return ids;
        });
        collect(now, online);
        deliver(now);
        store.prune(now);
    }

    private String money(long cents) {
        return Money.format(cents, ctx.game.config().currencySymbol());
    }

    private static String name(String raw) {
        return raw == null || raw.isBlank() ? "someone" : BridgeFormat.escapeMarkdown(raw);
    }

    private void collect(long now, Set<UUID> online) {
        poll(NotifyKind.PAYMENT, "pay", "eco_log",
                "SELECT l.id, l.created_at, l.to_uuid, l.amount, p.name FROM eco_log l LEFT JOIN players p ON p.uuid = l.from_uuid"
                        + " WHERE l.id > ? AND l.type = 'PAY' ORDER BY l.id LIMIT 200",
                r -> new News(r.getLong(1), r.getLong(2), r.getString(3), name(r.getString(5)) + " paid you " + money(r.getLong(4)) + ".", "pay:" + r.getLong(1)), now, online);
        poll(NotifyKind.AUCTION, "sale", "eco_log",
                "SELECT id, created_at, to_uuid, amount, type, note FROM eco_log WHERE id > ? AND type IN ('AUCTION_SALE','AUCTION_REFUND') ORDER BY id LIMIT 200",
                r -> new News(r.getLong(1), r.getLong(2), r.getString(3), r.getString(5).equals("AUCTION_SALE")
                        ? "Your auction sold: " + name(r.getString(6)) + " (you got " + money(r.getLong(4)) + ")."
                        : name(r.getString(6)) + ": your bid of " + money(r.getLong(4)) + " was returned.", "auction:" + r.getLong(1)), now, online);
        poll(NotifyKind.AUCTION, "delivery", "mc_deliveries",
                "SELECT id, created_at, uuid FROM mc_deliveries WHERE id > ? ORDER BY id LIMIT 200",
                r -> new News(r.getLong(1), r.getLong(2), r.getString(3), "An item is waiting for you: use /collect in Minecraft.", "delivery:" + r.getLong(1)), now, online);
        poll(NotifyKind.MAIL, "mail", "mc_mail",
                "SELECT id, created_at, to_uuid, from_name FROM mc_mail WHERE id > ? ORDER BY id LIMIT 200",
                r -> new News(r.getLong(1), r.getLong(2), r.getString(3), "You have mail from " + name(r.getString(4)) + ". Read it with /mail in Minecraft.", "mail:" + r.getLong(1)), now, online);
        poll(NotifyKind.PUNISHMENT, "sanction", "mc_sanctions",
                "SELECT id, created_at, target_uuid, kind, reason, expires_at FROM mc_sanctions WHERE id > ? ORDER BY id LIMIT 200",
                r -> new News(r.getLong(1), r.getLong(2), r.getString(3), "You were " + (r.getString(4).equals("BAN") ? "banned from" : "kicked from")
                        + " the Minecraft server (case B" + r.getLong(1) + "): " + name(r.getString(5)) + until(r, 6) + " You can appeal with `/mcappeal`.", "sanction:" + r.getLong(1)), now, online);
        poll(NotifyKind.PUNISHMENT, "punishment", "mc_punishments",
                "SELECT id, created_at, target_uuid, kind, reason, expires_at FROM mc_punishments WHERE id > ? ORDER BY id LIMIT 200",
                r -> new News(r.getLong(1), r.getLong(2), r.getString(3), "You were " + (r.getString(4).equals("MUTE") ? "muted" : "warned")
                        + " in Minecraft (case P" + r.getLong(1) + "): " + name(r.getString(5)) + until(r, 6), "punishment:" + r.getLong(1)), now, online);
        appeals(now);
        events(now);
    }

    private static String until(ResultSet r, int column) throws SQLException {
        long at = r.getLong(column);
        return r.wasNull() ? "." : ", until <t:" + at + ":f>.";
    }

    private void poll(NotifyKind kind, String source, String table, String sql, Mapper mapper, long now, Set<UUID> online) {
        String name = "notify." + source;
        long cursor = cursors.get(name, "SELECT MAX(id) FROM " + table);
        List<News> rows = ctx.db.query(sql, mapper::map, cursor);
        for (News n : rows) {
            if (n.at() >= now - Cursors.STALE_SECONDS && n.uuid() != null && !n.uuid().isEmpty()) tell(kind, n, online, now);
        }
        if (!rows.isEmpty()) cursors.set(name, rows.get(rows.size() - 1).cursor());
    }

    private void tell(NotifyKind kind, News n, Set<UUID> online, long now) {
        UUID uuid;
        try {
            uuid = UUID.fromString(n.uuid());
        } catch (IllegalArgumentException e) {
            return; // a system account
        }
        String discordId = ctx.links.getDiscordId(uuid);
        if (discordId == null || !wants(discordId, kind)) return;
        // Someone who is playing has already seen it in game.
        if (online.contains(uuid) && store.settings(discordId).offlineOnly()) return;
        store.enqueue(discordId, kind, n.dedupe(), n.body(), now);
    }

    boolean wants(String discordId, NotifyKind kind) {
        return NotifyRules.wanted(store.choice(discordId, kind), ctx.setting("notifications.default-on"), ctx.setting(kind.settingKey()));
    }

    /** Decisions have no number of their own, so they are read by time; the queue refuses the same one twice. */
    private void appeals(long now) {
        long since = cursors.get("notify.appeal", "SELECT MAX(COALESCE(decided_at, 0)) FROM mc_appeals");
        List<News> rows = ctx.db.query("SELECT id, decided_at, player_uuid, case_ref, status, note FROM mc_appeals WHERE decided_at >= ? AND decided_at > ? ORDER BY decided_at LIMIT 200",
                r -> new News(r.getLong(2), r.getLong(2), r.getString(3), "Your appeal for case " + r.getString(4) + " was "
                        + (r.getString(5).equals("ACCEPTED") ? "accepted" : "denied") + (r.getString(6) == null ? "." : ": " + name(r.getString(6))),
                        "appeal:" + r.getLong(1)), since, now - Cursors.STALE_SECONDS);
        for (News n : rows) tell(NotifyKind.APPEAL, n, Set.of(), now);
        if (!rows.isEmpty()) cursors.set("notify.appeal", rows.get(rows.size() - 1).cursor());
    }

    /** People going to an event hear about it half an hour before, also when they are not linked. */
    private void events(long now) {
        for (EventStore.Event e : events.startingBetween(now, now + 1800)) {
            if (!ctx.modules.isOn(e.guildId(), "events")) continue;
            for (String discordId : events.withAnswer(e.id(), EventStore.Answer.GOING)) {
                if (wants(discordId, NotifyKind.EVENT)) {
                    store.enqueue(discordId, NotifyKind.EVENT, "event:" + e.id(), "**" + BridgeFormat.escapeMarkdown(e.title()) + "** starts <t:" + e.startsAt() + ":R>.", now);
                }
            }
        }
    }

    private void deliver(long now) {
        JDA jda = ctx.connected();
        int hour = Instant.ofEpochSecond(now).atOffset(ZoneOffset.UTC).getHour();
        int done = 0;
        for (String discordId : store.waitingUsers()) {
            if (jda == null || done >= USERS_PER_RUN) return;
            NotifyStore.Settings s = store.settings(discordId);
            if (NotifyRules.quiet(s.quietFrom(), s.quietTo(), hour)) continue;
            List<NotifyStore.Queued> rows = store.waiting(discordId, MESSAGES_PER_DM);
            if (rows.isEmpty()) continue;
            done++;
            try {
                jda.retrieveUserById(discordId).complete().openPrivateChannel().complete()
                        .sendMessage(NotifyRules.digest(rows.stream().map(NotifyStore.Queued::body).toList())).complete();
                store.sent(rows, now);
            } catch (RuntimeException e) {
                store.failed(rows, now); // DMs closed or Discord trouble: two more tries, then it is dropped
            }
        }
    }
}
