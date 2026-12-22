package com.mcserver.discordbot.game.economy;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Economy API for the rest of Minecord. Everything that touches the disk runs on the database thread
 * and answers on the main thread; online players' balances are cached so cheap checks (like "can you
 * afford this?") never wait. The ledger itself is {@link EconomyStore}.
 */
public final class EconomyService implements Listener {

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final EconomyStore store;
    private final BalanceCache cache = new BalanceCache();

    private volatile List<EconomyStore.TopEntry> topCache = List.of();
    private volatile long topCachedAt;
    private volatile long[] totalsCache = {0, 0};

    public EconomyService(Plugin plugin, Database db, GameConfig config, EconomyStore store) {
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.store = store;
    }

    public EconomyStore store() {
        return store;
    }

    public long startingCents() {
        double start = config.decimal("economy.starting-balance", 100);
        return start <= 0 ? 0 : Math.min(Money.MAX_CENTS, Math.round(start * 100));
    }

    // ---- account lifecycle

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        load(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        cache.quit(event.getPlayer().getUniqueId());
    }

    public void loadOnline(Iterable<? extends Player> players) {
        for (Player p : players) load(p.getUniqueId());
    }

    /** Called when the economy module is switched off: nothing would keep cached balances current. */
    public void unloadAll() {
        cache.clear();
    }

    private void load(UUID uuid) {
        cache.join(uuid);
        long start = startingCents();
        db.async(() -> cache.put(uuid, store.ensureAccount(uuid, start)));
    }

    /** Cached balance of an online player, or null if not loaded yet. Safe on any thread. */
    public Long balanceIfAvailable(UUID uuid) {
        return cache.get(uuid);
    }

    private void refresh(UUID... uuids) {
        for (UUID uuid : uuids) {
            if (!cache.contains(uuid)) continue;
            try {
                Long balance = store.find(uuid);
                if (balance != null) cache.put(uuid, balance);
            } catch (RuntimeException e) {
                // The money already moved: forget the stale number rather than report the operation as failed.
                cache.remove(uuid);
                plugin.getLogger().warning("Could not refresh a balance: " + e.getMessage());
            }
        }
        topCachedAt = 0; // next /baltop re-reads
    }

    /** Reads a balance again after another part of the plugin paid into it. Blocking: database thread. */
    public void refreshNow(UUID uuid) {
        refresh(uuid);
    }

    // ---- async operations (callbacks run on the main thread; a null result means a database failure)

    public void balanceAsync(UUID uuid, Consumer<Long> then) {
        Tasks.db(plugin, db, () -> {
            Long balance = store.find(uuid);
            return balance != null ? balance : store.ensureAccount(uuid, startingCents());
        }, then);
    }

    public void payAsync(UUID from, UUID to, long cents, Consumer<EconomyStore.Result> then) {
        Tasks.db(plugin, db, () -> {
            EconomyStore.Result result = store.transfer(from, to, cents, "Player payment", startingCents());
            if (result.ok()) refresh(from, to);
            return result;
        }, then);
    }

    /** Blocking payment for callers that are already off the main thread (Discord). */
    public EconomyStore.Result payNow(UUID from, UUID to, long cents, String note) {
        EconomyStore.Result result = store.transfer(from, to, cents, note, startingCents());
        if (result.ok()) refresh(from, to);
        return result;
    }

    /** Blocking staff give or take for callers off the main thread (Discord). Taking more than they have empties the account. */
    public EconomyStore.Result adjustNow(UUID target, boolean give, long cents, String actor) {
        long have = store.ensureAccount(target, startingCents());
        long amount = give ? cents : Math.min(cents, have);
        EconomyStore.Result result = give ? store.deposit(target, amount, "ADMIN_GIVE", actor, "From Discord")
                : store.withdraw(target, amount, "ADMIN_TAKE", actor, "From Discord");
        if (result.ok()) refresh(target);
        return result;
    }

    /** Opens an account that does not exist yet. Blocking. */
    public void openNow(UUID uuid, long startingCents) {
        store.ensureAccount(uuid, startingCents);
    }

    /** Money that another plugin gives or takes; taking fails when there is not enough. Blocking. */
    public EconomyStore.Result pluginNow(UUID who, boolean give, long cents, String type, String actor, String note, long startingCents) {
        store.ensureAccount(who, startingCents);
        EconomyStore.Result result = give ? store.deposit(who, cents, type, actor, note) : store.withdraw(who, cents, type, actor, note);
        if (result.ok()) refresh(who);
        return result;
    }

    public void depositAsync(UUID to, long cents, String type, String actor, String note, Consumer<EconomyStore.Result> then) {
        Tasks.db(plugin, db, () -> {
            EconomyStore.Result result = store.deposit(to, cents, type, actor, note);
            if (result.ok()) refresh(to);
            return result;
        }, then);
    }

    /** Takes money; the callback gets true only if it was really taken. */
    public void withdrawAsync(UUID from, long cents, String type, String note, Consumer<Boolean> then) {
        Tasks.db(plugin, db, () -> {
            EconomyStore.Result result = store.withdraw(from, cents, type, "system", note);
            if (result.ok()) refresh(from);
            return result.ok();
        }, ok -> then.accept(Boolean.TRUE.equals(ok)));
    }

    public void adminAsync(UUID target, String action, long cents, String actor, Consumer<EconomyStore.Result> then) {
        Tasks.db(plugin, db, () -> {
            store.ensureAccount(target, startingCents());
            EconomyStore.Result result = switch (action) {
                case "give" -> store.deposit(target, cents, "ADMIN_GIVE", actor, "");
                case "take" -> {
                    // Taking more than they have empties the account instead of failing: admins want the end state.
                    Long have = store.find(target);
                    long amount = have == null ? cents : Math.min(cents, have);
                    yield amount <= 0 ? store.set(target, 0, actor, "ADMIN_TAKE") : store.withdraw(target, amount, "ADMIN_TAKE", actor, "");
                }
                case "set" -> store.set(target, cents, actor, "ADMIN_SET");
                case "reset" -> store.set(target, startingCents(), actor, "ADMIN_RESET");
                default -> new EconomyStore.Result(EconomyStore.Status.INVALID, -1, -1);
            };
            if (result.ok()) refresh(target);
            return result;
        }, then);
    }

    /** The richest players, cached for 30 seconds. */
    public void topAsync(int page, int perPage, Consumer<TopPage> then) {
        Tasks.db(plugin, db, () -> {
            long now = System.currentTimeMillis();
            if (now - topCachedAt > 30_000) {
                topCache = store.top(100, 0);
                totalsCache = store.totals();
                topCachedAt = now;
            }
            int from = (int) Math.min(Integer.MAX_VALUE, Math.max(0L, (page - 1L) * perPage));
            List<EconomyStore.TopEntry> all = topCache;
            List<EconomyStore.TopEntry> slice = from >= all.size() ? List.of() : all.subList(from, Math.min(all.size(), from + perPage));
            return new TopPage(slice, from, Math.min(all.size(), 100), totalsCache[0], totalsCache[1]);
        }, then);
    }

    public record TopPage(List<EconomyStore.TopEntry> entries, int offset, int listed, long accounts, long circulating) { }

    public void historyAsync(UUID uuid, int page, int perPage, Consumer<List<EconomyStore.LogEntry>> then) {
        Tasks.db(plugin, db, () -> store.history(uuid, perPage, Math.max(0, (page - 1) * perPage)), then);
    }
}
