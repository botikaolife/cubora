package com.mcserver.discordbot.game.quests;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.jobs.JobCatalog;
import com.mcserver.discordbot.game.progress.Counters;
import com.mcserver.discordbot.game.progress.Progression;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.block.data.Ageable;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The {@code quests} module: every player gets {@code quests.per-day} daily quests from {@code gameplay.quests.pool}
 * (UTC days). {@code /quests} shows them with progress. Progress is counted in memory and saved every 10 seconds;
 * a finished quest pays its money, gives season XP and counts towards achievements.
 */
public final class QuestsModule implements CommandExecutor, TabCompleter, Listener {

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final SettingsService settings;
    private final QuestStore store;
    private final Progression progression;
    /** player -> quest id -> progress not yet saved. */
    private final Map<UUID, Map<String, Long>> pending = new ConcurrentHashMap<>();
    private volatile List<QuestCatalog.Quest> pool = List.of();
    private BukkitTask flusher;

    public QuestsModule(Plugin plugin, Database db, GameConfig config, SettingsService settings, QuestStore store, Progression progression) {
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.settings = settings;
        this.store = store;
        this.progression = progression;
    }

    static long today() {
        return LocalDate.now(ZoneOffset.UTC).toEpochDay();
    }

    public void start() {
        stop();
        reload();
        flusher = Bukkit.getScheduler().runTaskTimer(plugin, () -> db.async(this::flush), 200L, 200L);
    }

    public void stop() {
        if (flusher != null) flusher.cancel();
        flusher = null;
        db.async(this::flush);
    }

    public void reload() {
        QuestCatalog.Parsed parsed = QuestCatalog.parse(config.strings("quests.pool"));
        for (String e : parsed.errors()) plugin.getLogger().warning("Quest skipped: " + e);
        pool = parsed.quests();
    }

    private List<QuestCatalog.Quest> mine(UUID id, long day) {
        return QuestCatalog.assign(pool, id, day, (int) settings.getInt("quests.per-day"));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (e.getBlock().getBlockData() instanceof Ageable crop && crop.getAge() < crop.getMaximumAge()) return;
        count(e.getPlayer(), JobCatalog.Action.BREAK, e.getBlock().getType().name());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onKill(EntityDeathEvent e) {
        Player killer = e.getEntity().getKiller();
        if (killer != null && !(e.getEntity() instanceof Player)) count(killer, JobCatalog.Action.KILL, e.getEntityType().name());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        if (e.getState() == PlayerFishEvent.State.CAUGHT_FISH && e.getCaught() instanceof Item item) {
            count(e.getPlayer(), JobCatalog.Action.FISH, item.getItemStack().getType().name());
        }
    }

    private void count(Player player, JobCatalog.Action action, String name) {
        if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) return;
        if (!player.hasPermission("minecord.quests")) return;
        for (QuestCatalog.Quest q : mine(player.getUniqueId(), today())) {
            if (q.action() == action && JobCatalog.match(List.of(new JobCatalog.Entry("", action, q.target(), 0, 0)), action, name) != null) {
                pending.computeIfAbsent(player.getUniqueId(), k -> new ConcurrentHashMap<>()).merge(q.id(), 1L, Long::sum);
            }
        }
    }

    /** Database thread. Progress counted just before midnight UTC is saved to the new day; that edge is accepted. */
    private void flush() {
        long day = today();
        long now = Instant.now().getEpochSecond();
        for (UUID id : new ArrayList<>(pending.keySet())) {
            Map<String, Long> deltas = pending.remove(id);
            if (deltas == null) continue;
            for (QuestCatalog.Quest q : mine(id, day)) {
                Long delta = deltas.get(q.id());
                if (delta == null) continue;
                try {
                    if (store.advance(id, day, q, delta, now)) {
                        progression.tell(id, "§a[Quests] Done: " + q.describe() + (q.cents() > 0 ? " §7(+" + Money.format(q.cents(), config.currencySymbol()) + ")" : ""));
                        progression.add(id, Counters.QUESTS, 1);
                        progression.seasonXp(id, q.seasonXp());
                    }
                } catch (RuntimeException e) {
                    plugin.getLogger().warning("Quest progress not saved: " + e.getMessage());
                }
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players have quests.");
            return true;
        }
        UUID id = player.getUniqueId();
        long day = today();
        List<QuestCatalog.Quest> quests = mine(id, day);
        if (quests.isEmpty()) {
            Msg.info(sender, "There are no quests on this server.");
            return true;
        }
        Tasks.db(plugin, db, () -> { flush(); return store.progress(id, day); }, states -> {
            if (states == null) {
                Msg.err(sender, "Could not load your quests.");
                return;
            }
            sender.sendMessage("§8§m      §r §bToday's quests §7(new at midnight UTC) §8§m      ");
            for (QuestCatalog.Quest q : quests) {
                QuestStore.State s = states.getOrDefault(q.id(), new QuestStore.State(0, false));
                String reward = (q.cents() > 0 ? Money.format(q.cents(), config.currencySymbol()) : "")
                        + (q.seasonXp() > 0 ? (q.cents() > 0 ? " + " : "") + q.seasonXp() + " season XP" : "");
                sender.sendMessage((s.completed() ? "§a✔ " : "§7• ") + "§f" + q.describe() + " §8(" + Math.min(s.progress(), q.count()) + "/" + q.count() + ")"
                        + (reward.isEmpty() ? "" : " §7- " + reward));
            }
        });
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return List.of();
    }
}
