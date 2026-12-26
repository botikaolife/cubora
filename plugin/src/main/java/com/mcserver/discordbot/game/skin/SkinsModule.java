package com.mcserver.discordbot.game.skin;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * The {@code skins} module: with online mode off Minecraft tells nobody how a player looks, so everyone is Steve or
 * Alex. Here a player without a skin gets the one of the Minecraft account with the same name. Whoever has a skin
 * already, from a proxy or another plugin, keeps it. Only the look is taken: it proves nothing about who somebody is.
 */
public final class SkinsModule implements Listener {

    /** Plugins that look after skins themselves. */
    private static final List<String> OTHERS = List.of("SkinsRestorer", "SkinRestorer", "CustomSkinsManager", "SkinSystem");
    private static final long KEPT_MILLIS = TimeUnit.HOURS.toMillis(6);
    private static final int MOST_KEPT = 2000;
    /** Seconds a join waits for the skin. When it comes later the player gets it while they play. */
    private static final int PATIENCE = 2;

    private record Kept(CompletableFuture<SkinSource.Skin> skin, long at) { }

    private final Plugin plugin;
    private final SkinSource source;
    private final Map<String, Kept> known = new ConcurrentHashMap<>();
    private ExecutorService asking;

    public SkinsModule(Plugin plugin) {
        this(plugin, new SkinSource());
    }

    SkinsModule(Plugin plugin, SkinSource source) {
        this.plugin = plugin;
        this.source = source;
    }

    public void start() {
        asking = Executors.newFixedThreadPool(2, work -> {
            Thread thread = new Thread(work, "Cubora-Skins");
            thread.setDaemon(true);
            return thread;
        });
    }

    public void stop() {
        asking.shutdownNow();
        known.clear();
    }

    private static boolean others() {
        return OTHERS.stream().anyMatch(Bukkit.getPluginManager()::isPluginEnabled);
    }

    /** The skin of a name, asked once and then remembered for some hours. An answer that failed is asked for again. */
    CompletableFuture<SkinSource.Skin> skin(String name) {
        long now = System.currentTimeMillis();
        if (known.size() > MOST_KEPT) known.values().removeIf(k -> k.skin().isDone());
        return known.compute(name.toLowerCase(Locale.ROOT), (key, before) -> {
            if (before != null && now - before.at() < KEPT_MILLIS && !before.skin().isCompletedExceptionally()) return before;
            return new Kept(CompletableFuture.supplyAsync(() -> {
                try {
                    return source.find(name);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                } catch (java.io.IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }, asking), now);
        }).skin();
    }

    /** Not on the main thread. After password login, which decides which account a name is. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPreLogin(AsyncPlayerPreLoginEvent e) {
        if (Bukkit.getOnlineMode() || e.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) return;
        PlayerProfile profile = e.getPlayerProfile();
        if (profile.hasTextures() || !SkinSource.possible(e.getName()) || others()) return;
        try {
            SkinSource.Skin skin = skin(e.getName()).get(PATIENCE, TimeUnit.SECONDS);
            if (put(profile, skin)) e.setPlayerProfile(profile);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (TimeoutException | java.util.concurrent.ExecutionException | java.util.concurrent.RejectedExecutionException ignored) {
            // A look is no reason to keep anybody waiting.
        }
    }

    /** For an answer that took longer than the join. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (Bukkit.getOnlineMode() || p.getPlayerProfile().hasTextures() || !SkinSource.possible(p.getName()) || others()) return;
        Kept kept = known.get(p.getName().toLowerCase(Locale.ROOT));
        if (kept == null) return;
        kept.skin().thenAccept(skin -> Tasks.sync(plugin, () -> {
            if (!p.isOnline() || p.getPlayerProfile().hasTextures()) return;
            PlayerProfile profile = p.getPlayerProfile();
            if (put(profile, skin)) p.setPlayerProfile(profile);
        }));
    }

    private static boolean put(PlayerProfile profile, SkinSource.Skin skin) {
        if (skin.value().isEmpty()) return false;
        profile.setProperty(new ProfileProperty("textures", skin.value(), skin.signature()));
        return true;
    }
}
