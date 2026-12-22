package com.mcserver.discordbot.game.api;

import com.mcserver.discordbot.api.LandGuard;
import com.mcserver.discordbot.api.MinecordApi;
import com.mcserver.discordbot.api.MinecordEconomy;
import com.mcserver.discordbot.api.event.MinecordAchievementEvent;
import com.mcserver.discordbot.api.event.MinecordClaimEvent;
import com.mcserver.discordbot.api.event.MinecordEvent;
import com.mcserver.discordbot.api.event.MinecordGameEventEvent;
import com.mcserver.discordbot.api.event.MinecordLinkEvent;
import com.mcserver.discordbot.api.event.MinecordMatchEndEvent;
import com.mcserver.discordbot.api.event.MinecordModuleEvent;
import com.mcserver.discordbot.api.event.MinecordPunishmentEvent;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.arena.Match;
import com.mcserver.discordbot.game.clan.ClanBook;
import com.mcserver.discordbot.game.economy.EconomyService;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.gameevent.GameEvent;
import com.mcserver.discordbot.game.hook.Outside;
import com.mcserver.discordbot.game.hook.PlayerFacts;
import com.mcserver.discordbot.game.rank.Rank;
import com.mcserver.discordbot.game.rank.RankManager;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.ModuleManager;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicePriority;

import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Supplier;

/** The {@code api} module: {@link MinecordApi} as a Bukkit service, and the events other plugins can listen to. */
public final class ApiModule implements MinecordApi, MinecordEconomy, Listener {

    private static final String LEDGER = "PLUGIN";
    private static final int MAX_REASON = 100;

    private final Plugin plugin;
    private final Database db;
    private final SettingsService settings;
    private final ModuleManager modules;
    private final GameConfig config;
    private final EconomyService economy;
    private final RankManager ranks;
    private final Function<UUID, ClanBook.Clan> clans;
    private final Function<Location, UUID> claims;
    private final PlayerFacts facts;
    private final Outside outside;

    public ApiModule(Plugin plugin, Database db, SettingsService settings, ModuleManager modules, GameConfig config, EconomyService economy, RankManager ranks,
                     Function<UUID, ClanBook.Clan> clans, Function<Location, UUID> claims, PlayerFacts facts, Outside outside) {
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        this.modules = modules;
        this.config = config;
        this.economy = economy;
        this.ranks = ranks;
        this.clans = clans;
        this.claims = claims;
        this.facts = facts;
        this.outside = outside;
        modules.onStateChange((id, state) -> send(() -> new MinecordModuleEvent(id, state == ModuleManager.State.RUNNING)));
    }

    public void start() {
        Bukkit.getServicesManager().register(MinecordApi.class, this, plugin, ServicePriority.Normal);
    }

    public void stop() {
        Bukkit.getServicesManager().unregister(MinecordApi.class, this);
        for (Plugin p : Bukkit.getPluginManager().getPlugins()) if (p != plugin) outside.unguard(p);
    }

    @EventHandler
    public void onPluginDisable(PluginDisableEvent e) {
        if (e.getPlugin() != plugin) outside.unguard(e.getPlugin());
    }

    // ---- questions

    @Override
    public boolean isModuleRunning(String moduleId) {
        return modules.isRunning(moduleId);
    }

    @Override
    public Optional<MinecordEconomy> economy() {
        return modules.isRunning("economy") ? Optional.of(this) : Optional.empty();
    }

    /** Reads on the database thread and answers on the main thread; a failure becomes {@code otherwise}. */
    private <T> CompletableFuture<T> read(Supplier<T> work, T otherwise) {
        CompletableFuture<T> out = new CompletableFuture<>();
        Tasks.db(plugin, db, work, found -> out.complete(found == null ? otherwise : found));
        return out;
    }

    @Override
    public CompletableFuture<Optional<String>> discordId(UUID player) {
        return read(() -> Optional.ofNullable(db.queryOne("SELECT discord_id FROM links WHERE uuid = ?", r -> r.getString(1), player.toString())), Optional.empty());
    }

    @Override
    public CompletableFuture<Optional<UUID>> minecraftId(String discordId) {
        return read(() -> Optional.ofNullable(db.queryOne("SELECT uuid FROM links WHERE discord_id = ?", r -> UUID.fromString(r.getString(1)), discordId)), Optional.empty());
    }

    @Override
    public Optional<String> rank(Player player) {
        return ranks.rankOf(player).map(Rank::id);
    }

    @Override
    public Optional<String> clan(UUID player) {
        return modules.isRunning("clans") ? Optional.ofNullable(clans.apply(player)).map(c -> c.name) : Optional.empty();
    }

    @Override
    public Optional<UUID> claimOwner(Location at) {
        return modules.isRunning("claims") ? Optional.ofNullable(claims.apply(at)) : Optional.empty();
    }

    @Override
    public String placeholder(OfflinePlayer player, String name) {
        return facts.value(player, name);
    }

    @Override
    public void guardLand(Plugin by, LandGuard guard) {
        if (by == null || guard == null) throw new IllegalArgumentException("A plugin and a guard are needed");
        if (by == plugin) throw new IllegalArgumentException("Pass your own plugin");
        outside.guard(by, guard);
    }

    // ---- money

    @Override
    public OptionalLong cachedBalance(UUID player) {
        Long cents = economy.balanceIfAvailable(player);
        return cents == null ? OptionalLong.empty() : OptionalLong.of(cents);
    }

    @Override
    public CompletableFuture<Long> balance(UUID player) {
        return read(() -> {
            Long cents = economy.store().find(player);
            return cents == null ? economy.startingCents() : cents;
        }, 0L);
    }

    @Override
    public CompletableFuture<Result> deposit(Plugin by, UUID player, long cents, String reason) {
        return change(by, cents, () -> economy.pluginNow(player, true, cents, LEDGER, by.getName(), clean(reason), economy.startingCents()));
    }

    @Override
    public CompletableFuture<Result> withdraw(Plugin by, UUID player, long cents, String reason) {
        return change(by, cents, () -> economy.pluginNow(player, false, cents, LEDGER, by.getName(), clean(reason), economy.startingCents()));
    }

    @Override
    public CompletableFuture<Result> transfer(Plugin by, UUID from, UUID to, long cents, String reason) {
        return change(by, cents, () -> economy.payNow(from, to, cents, by.getName() + ": " + clean(reason)));
    }

    private CompletableFuture<Result> change(Plugin by, long cents, Supplier<EconomyStore.Result> work) {
        if (by == null) throw new IllegalArgumentException("Say which plugin changes the money");
        if (!modules.isRunning("economy") || !settings.getBoolean("api.money-changes")) return CompletableFuture.completedFuture(Result.NOT_ALLOWED);
        if (cents <= 0) return CompletableFuture.completedFuture(Result.INVALID);
        return read(() -> switch (work.get().status()) {
            case OK -> Result.OK;
            case INSUFFICIENT_FUNDS -> Result.NOT_ENOUGH;
            case RECEIVER_FULL -> Result.TOO_MUCH;
            default -> Result.INVALID;
        }, Result.FAILED);
    }

    private static String clean(String reason) {
        String r = reason == null ? "" : reason.replaceAll("[\\p{Cntrl}\u00a7]", " ").strip();
        return r.length() > MAX_REASON ? r.substring(0, MAX_REASON) : r;
    }

    @Override
    public String format(long cents) {
        return Money.format(cents, config.currencySymbol());
    }

    // ---- events

    private boolean sending() {
        return modules.isRunning("api") && settings.getBoolean("api.events");
    }

    private void send(Supplier<MinecordEvent> event) {
        if (sending()) Tasks.sync(plugin, () -> Bukkit.getPluginManager().callEvent(event.get()));
    }

    public void linked(UUID player, String discordId, boolean linked) {
        send(() -> new MinecordLinkEvent(player, discordId, linked));
    }

    public void punished(UUID player, String name, String kind, String by, String reason, Long expiresAt) {
        send(() -> new MinecordPunishmentEvent(player, name, kind, by, reason, expiresAt));
    }

    public void achieved(UUID player, String id, String title) {
        send(() -> new MinecordAchievementEvent(player, id, title));
    }

    public void gameEvent(GameEvent e, boolean started) {
        send(() -> new MinecordGameEventEvent(e.id, e.type.id(), e.title, started));
    }

    public void matchPlayed(Match.Result r) {
        if (r.decided()) send(() -> new MinecordMatchEndEvent(r.arena().name, r.arena().game.id(), List.copyOf(r.standing().winners())));
    }

    /** False when another plugin stopped the claim. Main thread. */
    public boolean mayClaim(Player player, Chunk chunk) {
        if (!sending()) return true;
        MinecordClaimEvent e = new MinecordClaimEvent(player, chunk);
        Bukkit.getPluginManager().callEvent(e);
        return !e.isCancelled();
    }
}
