package com.mcserver.discordbot.game.hook;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.clan.ClanBook;
import com.mcserver.discordbot.game.economy.EconomyService;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.rank.Rank;
import com.mcserver.discordbot.game.rank.RankManager;
import com.mcserver.discordbot.game.stats.StatsStore;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Money;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The values other plugins show about a player. Scoreboards ask many times a second, so nothing here waits for the
 * database: what is stored is kept for a while and read again in the background. Any thread.
 */
public final class PlayerFacts {

    /** Every name, for help and documentation. {@code top_1_name} works up to 10. */
    public static final List<String> NAMES = List.of("balance", "balance_raw", "rank", "clan", "clan_tag", "clan_role", "clan_members", "playtime", "playtime_hours", "kills", "deaths",
            "kd", "mob_kills", "logins", "linked", "homes", "platform", "top_1_name", "top_1_balance", "module_economy", "group", "group_ends");

    private static final long FRESH_MILLIS = 30_000;
    private static final int KEPT = 2000;
    private static final int TOP = 10;

    private record Stored(StatsStore.PlayerStats stats, Long balance, boolean linked, int homes, long at) { }

    private final Database db;
    private final GameConfig config;
    private final EconomyService economy;
    private final RankManager ranks;
    private final StatsStore stats;
    private final Function<UUID, ClanBook.Clan> clans;
    private final Outside outside;
    private final Predicate<String> running;
    private final Map<UUID, Stored> known = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> asking = new ConcurrentHashMap<>();
    private volatile List<EconomyStore.TopEntry> top = List.of();
    private volatile long topAt;
    private final AtomicBoolean topAsked = new AtomicBoolean();
    private volatile Function<UUID, String> groupOf = id -> "";
    private volatile Function<UUID, Long> groupEnds = id -> 0L;

    public PlayerFacts(Database db, GameConfig config, EconomyService economy, RankManager ranks, StatsStore stats, Function<UUID, ClanBook.Clan> clans, Outside outside,
                       Predicate<String> running) {
        this.db = db;
        this.config = config;
        this.economy = economy;
        this.ranks = ranks;
        this.stats = stats;
        this.clans = clans;
        this.outside = outside;
        this.running = running;
    }

    /** Permission groups: the name of the most important one and when it ends (0 = never). Any thread. */
    public void groups(Function<UUID, String> name, Function<UUID, Long> ends) {
        groupOf = name;
        groupEnds = ends;
    }

    /** Null for a name that does not exist; empty when there is nothing to show, for example because the module is off. */
    public String value(OfflinePlayer who, String asked) {
        String name = asked.toLowerCase(Locale.ROOT);
        if (name.startsWith("module_")) return running.test(name.substring(7)) ? "on" : "off";
        if (name.startsWith("top_")) return top(name);
        if (!NAMES.contains(name)) return null;
        if (who == null) return "";
        UUID id = who.getUniqueId();
        Player online = who.getPlayer();
        return switch (name) {
            case "balance", "balance_raw" -> {
                if (!running.test("economy")) yield "";
                Long cents = economy.balanceIfAvailable(id);
                if (cents == null) cents = stored(id).balance;
                yield cents == null ? "" : name.equals("balance") ? Money.format(cents, config.currencySymbol()) : cents / 100 + "." + (cents % 100 < 10 ? "0" : "") + cents % 100;
            }
            case "rank" -> online == null ? "" : ranks.rankOf(online).map(Rank::display).orElse("");
            case "group" -> running.test("groups") ? groupOf.apply(id) : "";
            case "group_ends" -> {
                long ends = running.test("groups") ? groupEnds.apply(id) : 0;
                yield ends == 0 ? "" : Durations.format(ends - System.currentTimeMillis() / 1000);
            }
            case "platform" -> outside.isBedrock(id) ? "bedrock" : "java";
            case "linked" -> stored(id).linked ? "yes" : "no";
            case "homes" -> running.test("homes") ? String.valueOf(stored(id).homes) : "";
            case "clan", "clan_tag", "clan_role", "clan_members" -> clan(id, name);
            default -> stats(stored(id).stats, name);
        };
    }

    private String clan(UUID id, String name) {
        ClanBook.Clan c = running.test("clans") ? clans.apply(id) : null;
        if (c == null) return "";
        return switch (name) {
            case "clan" -> c.name;
            case "clan_tag" -> c.tag;
            case "clan_members" -> String.valueOf(c.members().size());
            default -> {
                ClanBook.Member m = c.member(id);
                yield m == null ? "" : m.role().label();
            }
        };
    }

    private String stats(StatsStore.PlayerStats s, String name) {
        if (!running.test("stats")) return "";
        if (s == null) return name.equals("playtime") ? Durations.format(0) : "0";
        return switch (name) {
            case "playtime" -> Durations.format(s.playtimeSeconds());
            case "playtime_hours" -> String.valueOf(s.playtimeSeconds() / 3600);
            case "kills" -> String.valueOf(s.kills());
            case "deaths" -> String.valueOf(s.deaths());
            case "kd" -> String.valueOf(s.kdRatio());
            case "mob_kills" -> String.valueOf(s.mobKills());
            default -> String.valueOf(s.joins());
        };
    }

    /** {@code top_<place>_name} and {@code top_<place>_balance}. */
    private String top(String name) {
        String[] part = name.split("_");
        if (part.length != 3 || !part[1].matches("\\d{1,2}") || !(part[2].equals("name") || part[2].equals("balance"))) return null;
        int place = Integer.parseInt(part[1]);
        if (place < 1 || place > TOP) return null;
        if (!running.test("economy")) return "";
        if (System.currentTimeMillis() - topAt > FRESH_MILLIS && topAsked.compareAndSet(false, true)) {
            db.async(() -> {
                try {
                    top = economy.store().top(TOP, 0);
                } finally {
                    topAt = System.currentTimeMillis();
                    topAsked.set(false);
                }
            });
        }
        List<EconomyStore.TopEntry> now = top;
        if (place > now.size()) return "";
        EconomyStore.TopEntry e = now.get(place - 1);
        return part[2].equals("name") ? e.name() : Money.format(e.balance(), config.currencySymbol());
    }

    private Stored stored(UUID id) {
        Stored s = known.get(id);
        if ((s == null || System.currentTimeMillis() - s.at > FRESH_MILLIS) && asking.putIfAbsent(id, true) == null) {
            db.async(() -> {
                try {
                    if (known.size() > KEPT) known.clear();
                    known.put(id, read(id));
                } finally {
                    asking.remove(id);
                }
            });
        }
        return s == null ? new Stored(null, null, false, 0, 0) : s;
    }

    private Stored read(UUID id) {
        Long homes = db.queryOne("SELECT COUNT(*) FROM homes WHERE uuid = ?", r -> r.getLong(1), id.toString());
        Long links = db.queryOne("SELECT COUNT(*) FROM links WHERE uuid = ?", r -> r.getLong(1), id.toString());
        return new Stored(stats.find(id), economy.store().find(id), links != null && links > 0, homes == null ? 0 : homes.intValue(), System.currentTimeMillis());
    }

    /** Reads someone who just joined, so the first question already has an answer. */
    public void warm(UUID id) {
        stored(id);
    }

    public void forget(UUID id) {
        known.remove(id);
    }

    public void clear() {
        known.clear();
        top = List.of();
        topAt = 0;
    }
}
