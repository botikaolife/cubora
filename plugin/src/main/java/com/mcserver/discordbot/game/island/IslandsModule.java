package com.mcserver.discordbot.game.island;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.SavedLocation;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.mode.BlockJobs;
import com.mcserver.discordbot.game.mode.Grid;
import com.mcserver.discordbot.game.mode.LandGuard;
import com.mcserver.discordbot.game.mode.ModeWorlds;
import com.mcserver.discordbot.game.progress.Deliveries;
import com.mcserver.discordbot.game.progress.Progression;
import com.mcserver.discordbot.game.progress.RewardSpec;
import com.mcserver.discordbot.game.teleport.TeleportService;
import com.mcserver.discordbot.game.util.Confirm;
import com.mcserver.discordbot.game.util.Inventories;
import com.mcserver.discordbot.game.util.Invites;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Places;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.TreeType;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.EntityBlockFormEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The {@code islands} module (Skyblock): a void world where a team starts on a small island and builds outwards.
 * Only members build on an island; its protected area grows with paid upgrades; its level comes from the blocks on it;
 * challenges swap items for rewards once per island. Main thread, with SQL on the database thread.
 */
public final class IslandsModule extends LandGuard implements CommandExecutor, TabCompleter {

    public static final String ADMIN = "cubora.islands.admin";
    public static final String BYPASS = "cubora.islands.bypass";
    private static final int LEVEL_WAIT_SECONDS = 60;
    private static final int HINT_SECONDS = 120;

    private static final class Island {
        final long id;
        final UUID owner;
        final Grid.Cell cell;
        final Map<UUID, String> members = new LinkedHashMap<>();
        int size;
        boolean locked;
        long level;
        int upgrades;
        String home;
        long counted;

        Island(IslandStore.Row r) {
            id = r.id();
            owner = r.owner();
            cell = Grid.spiral((int) r.id());
            size = r.size();
            locked = r.locked();
            level = r.level();
            upgrades = r.upgrades();
            home = r.home();
        }

        int x() {
            return cell.x() * Grid.ISLAND_GAP;
        }

        int z() {
            return cell.z() * Grid.ISLAND_GAP;
        }

        String ownerName() {
            return members.getOrDefault(owner, "someone");
        }
    }

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final SettingsService settings;
    private final IslandStore store;
    private final ModeWorlds worlds;
    private final TeleportService teleports;
    private final Progression progression;
    private final Deliveries deliveries;
    private final PlayerDirectory directory;
    private final AuditLog audit;
    private final BlockJobs jobs;
    private final Confirm confirm = new Confirm();
    private final Invites invites = new Invites();
    private final Map<Grid.Cell, Island> byCell = new HashMap<>();
    private final Map<UUID, Island> byMember = new HashMap<>();
    private final Set<UUID> busy = new HashSet<>();
    /** When players of an island last heard how to get their lava back. */
    private final Map<Long, Long> hinted = new HashMap<>();
    private final NamespacedKey helped;
    private IslandRules.Config rules = new IslandRules.Config(Map.of(), Map.of(), List.of());
    private ModeWorlds.Layout layout;
    private boolean loaded;
    private java.util.function.Predicate<Player> moneyOff = p -> false;

    public IslandsModule(Plugin plugin, Database db, GameConfig config, SettingsService settings, IslandStore store, ModeWorlds worlds,
                         TeleportService teleports, Progression progression, Deliveries deliveries, PlayerDirectory directory, AuditLog audit) {
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.settings = settings;
        this.store = store;
        this.worlds = worlds;
        this.teleports = teleports;
        this.progression = progression;
        this.deliveries = deliveries;
        this.directory = directory;
        this.audit = audit;
        this.jobs = new BlockJobs(plugin);
        this.helped = new NamespacedKey(plugin, "island_helped");
    }

    public void start() {
        loaded = false;
        reload();
        layout = worlds.layout(ModeWorlds.Kind.ISLANDS);
        if (layout != null && worlds.load(ModeWorlds.Kind.ISLANDS, layout) == null) throw new IllegalStateException("the island world could not be loaded");
        Tasks.db(plugin, db, () -> new Object[] {store.all(), store.members()}, data -> {
            if (data == null) {
                plugin.getLogger().warning("Islands could not be loaded; the island world stays locked until the module is restarted.");
                return;
            }
            byCell.clear();
            byMember.clear();
            Map<Long, Island> byId = new HashMap<>();
            for (Object o : (List<?>) data[0]) {
                Island i = new Island((IslandStore.Row) o);
                byId.put(i.id, i);
                byCell.put(i.cell, i);
            }
            for (Object o : (List<?>) data[1]) {
                IslandStore.Member m = (IslandStore.Member) o;
                Island i = byId.get(m.island());
                if (i == null) continue;
                i.members.put(m.uuid(), m.name());
                byMember.put(m.uuid(), i);
            }
            loaded = true;
        });
    }

    public void reload() {
        rules = IslandRules.parse(config.strings("islands.challenges"), config.strings("islands.values"), name -> {
            Material m = Material.matchMaterial(name);
            return m != null && m.isItem() && !m.isAir();
        });
        for (String line : rules.problems()) plugin.getLogger().warning("Island line skipped: " + line);
    }

    public void stop() {
        jobs.stop();
        byCell.clear();
        byMember.clear();
        busy.clear();
        confirm.clear();
        invites.clear();
        forgetWarnings();
        layout = null;
        loaded = false;
    }

    // ---- protection

    @Override
    protected boolean covers(World world) {
        return layout != null && world.getName().equals(layout.world());
    }

    private Island at(int x, int z) {
        Island i = byCell.get(Grid.islandCell(x, z));
        return i != null && Grid.within(x, z, i.x(), i.z(), i.size) ? i : null;
    }

    @Override
    protected Object region(World world, int x, int z) {
        return at(x, z);
    }

    @Override
    protected boolean mayBuild(Player player, Location at) {
        if (!loaded) return false;
        if (player.hasPermission(BYPASS)) return true;
        Island i = at(at.getBlockX(), at.getBlockZ());
        return i != null && i.members.containsKey(player.getUniqueId());
    }

    @Override
    protected boolean mayUse(Player player, Location at) {
        return mayBuild(player, at) || loaded && settings.getBoolean("islands.visitors-use") && at(at.getBlockX(), at.getBlockZ()) != null;
    }

    @Override
    protected String refusal(Player player, Location at) {
        if (!loaded) return "Islands are still loading; try again in a moment.";
        Island i = at(at.getBlockX(), at.getBlockZ());
        return i == null ? "This is outside the island's area. /island upgrade makes it larger." : "This island belongs to " + i.ownerName() + ".";
    }

    /** Creepers may damage the island they are on; explosions between islands break nothing. */
    @Override
    protected boolean explosionsBreak(Location at) {
        return at(at.getBlockX(), at.getBlockZ()) != null;
    }

    @Override
    protected boolean spreads(Object from, Object to) {
        return from == to;
    }

    @Override
    protected boolean mayFight(Player attacker, Player victim) {
        return settings.getBoolean("islands.pvp");
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onPortal(PlayerPortalEvent e) {
        if (covers(e.getFrom().getWorld())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onEntityPortal(EntityPortalEvent e) {
        if (covers(e.getFrom().getWorld())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onVoid(EntityDamageEvent e) {
        if (e.getCause() != EntityDamageEvent.DamageCause.VOID || !(e.getEntity() instanceof Player p) || !covers(p.getWorld())) return;
        if (!rescues(p)) return;
        e.setCancelled(true);
        rescue(p);
    }

    private boolean rescues(Player p) {
        return settings.getBoolean("islands.void-rescue") && !p.isDead() && p.getGameMode() != org.bukkit.GameMode.SPECTATOR;
    }

    /** Below the lowest block nothing can catch a player any more, so there is no need to wait until the void hurts. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFall(org.bukkit.event.player.PlayerMoveEvent e) {
        if (e.getTo().getY() < e.getTo().getWorld().getMinHeight() && covers(e.getTo().getWorld()) && rescues(e.getPlayer())) rescue(e.getPlayer());
    }

    private void rescue(Player p) {
        Island i = byMember.get(p.getUniqueId());
        p.leaveVehicle();
        p.setFallDistance(0);
        p.setVelocity(new org.bukkit.util.Vector());
        p.teleport(i == null ? Bukkit.getWorlds().get(0).getSpawnLocation() : home(i));
        Msg.info(p, "You fell. Back on the island.");
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent e) {
        Island i = byMember.get(e.getPlayer().getUniqueId());
        if (i != null && covers(e.getPlayer().getWorld()) && !e.isBedSpawn() && !e.isAnchorSpawn()) e.setRespawnLocation(home(i));
    }

    private World world() {
        return layout == null ? null : Bukkit.getWorld(layout.world());
    }

    public boolean has(UUID player) {
        return byMember.containsKey(player);
    }

    /** Makes the island world unless there is one. Null when it stands, or the reason it does not. */
    public String makeWorld(String actor) {
        if (layout != null) return null;
        String problem = worlds.create(ModeWorlds.Kind.ISLANDS, (int) settings.getInt("islands.size"), Grid.ISLAND_GAP, now());
        if (problem != null) return problem;
        layout = worlds.layout(ModeWorlds.Kind.ISLANDS);
        audit.record(actor, "island-world", layout.world(), "");
        return null;
    }

    /** Where money can't be used although the economy is on. */
    public void moneyOff(java.util.function.Predicate<Player> rule) {
        moneyOff = rule;
    }

    private boolean noMoney(Player player) {
        return !settings.isModuleEnabled("economy") || moneyOff.test(player);
    }

    private Location home(Island i) {
        SavedLocation saved = Places.read(i.home);
        Location at = saved == null ? null : saved.toLocation();
        return at != null ? at : new Location(world(), i.x() + 0.5, ModeWorlds.GROUND + 1, i.z() + 2.5, 180, 0);
    }

    // ---- commands

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = command.getName().equals("skillissue") ? "help-me" : args.length == 0 ? "home" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("admin")) {
            admin(sender, args);
            return true;
        }
        if (sub.equals("top")) {
            top(sender);
            return true;
        }
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players have an island.");
            return true;
        }
        if (world() == null) {
            Msg.err(player, "There is no island world yet." + (player.hasPermission(ADMIN) ? " Make it with /island admin createworld." : ""));
            return true;
        }
        if (!loaded) {
            Msg.err(player, "Islands are still loading; try again in a moment.");
            return true;
        }
        switch (sub) {
            case "help-me" -> helper(player);
            case "create" -> create(player);
            case "home", "go" -> {
                Island i = mine(player);
                if (i != null) teleports.teleport(player, home(i), "home", "your island", true, null);
            }
            case "visit" -> {
                if (args.length != 2) Msg.info(player, "Usage: /island visit <player>");
                else Lookup.player(plugin, db, directory, player, args[1], who -> visit(player, who));
            }
            case "sethome" -> {
                Island i = mine(player);
                if (i == null) return true;
                Location at = player.getLocation();
                if (!covers(player.getWorld()) || at(at.getBlockX(), at.getBlockZ()) != i) {
                    Msg.err(player, "Stand on your island first.");
                    return true;
                }
                i.home = Places.write(SavedLocation.of(at));
                String home = i.home;
                db.async(() -> store.setHome(i.id, home));
                Msg.ok(player, "Your island home is here now.");
            }
            case "info" -> info(player);
            case "invite" -> invite(player, args);
            case "accept" -> accept(player, args);
            case "kick" -> kick(player, args);
            case "leave" -> leave(player);
            case "delete" -> delete(player);
            case "lock", "unlock" -> {
                Island i = mineAsOwner(player);
                if (i == null) return true;
                i.locked = sub.equals("lock");
                db.async(() -> store.setLocked(i.id, i.locked));
                Msg.ok(player, i.locked ? "Visitors can no longer come to your island." : "Everyone may visit your island.");
            }
            case "upgrade" -> upgrade(player);
            case "level" -> level(player);
            case "challenges" -> challenges(player);
            case "complete" -> complete(player, args);
            default -> {
                Msg.info(player, "/island create | home | sethome | info | visit <player> | invite <player> | accept <player> | kick <player> | leave | lock | unlock | upgrade | level | top | challenges | complete <id> | delete");
                if (player.hasPermission(ADMIN)) Msg.info(player, "/island admin createworld | delete <player>");
            }
        }
        return true;
    }

    private Island mine(Player player) {
        Island i = byMember.get(player.getUniqueId());
        if (i == null) Msg.err(player, "You have no island. /island create starts one.");
        return i;
    }

    private Island mineAsOwner(Player player) {
        Island i = mine(player);
        if (i != null && !i.owner.equals(player.getUniqueId())) {
            Msg.err(player, "Only the owner of the island can do that.");
            return null;
        }
        return i;
    }

    private void create(Player player) {
        UUID uuid = player.getUniqueId();
        if (byMember.containsKey(uuid)) {
            Msg.err(player, "You already have an island. /island home takes you there.");
            return;
        }
        if (settings.getBoolean("islands.together")) {
            Island first = byCell.values().stream().min(java.util.Comparator.comparingLong(i -> i.id)).orElse(null);
            if (first != null) {
                join(player, first);
                return;
            }
            // Two who arrive at the same moment must not get two islands.
            if (!busy.isEmpty()) {
                Msg.info(player, "The island is being made. Try again in a moment.");
                return;
            }
        }
        if (!busy.add(uuid)) return;
        int size = (int) settings.getInt("islands.size");
        int even = size - size % 2;
        long wait = settings.getInt("islands.recreate-hours") * 3600L;
        Tasks.db(plugin, db, () -> store.create(uuid, player.getName(), even, wait, now()), id -> {
            busy.remove(uuid);
            if (id == null) Msg.err(player, "Could not start an island (database error).");
            else if (id == -1) Msg.err(player, "You already have an island.");
            else if (id == -2) Msg.err(player, "You deleted an island not long ago. Wait before starting another, or join a friend's.");
            else {
                Island i = new Island(new IslandStore.Row(id, uuid, even, false, 0, 0, ""));
                if (!settings.getBoolean("islands.visitors")) {
                    i.locked = true;
                    db.async(() -> store.setLocked(i.id, true));
                }
                i.members.put(uuid, player.getName());
                byCell.put(i.cell, i);
                byMember.put(uuid, i);
                World world = world();
                if (world == null) return;
                world.getChunkAtAsync(i.x() >> 4, i.z() >> 4).thenAccept(c -> Tasks.sync(plugin, () -> {
                    build(world, i.x(), i.z());
                    if (!player.isOnline()) return;
                    Msg.ok(player, "Your island is ready. /island challenges shows what to do first.");
                    teleports.teleport(player, home(i), "home", "your island", false, null);
                }));
            }
        });
    }

    // ---- a broken generator

    /** Lava bucket, ice and sapling for who lost theirs. One wait counts for the player, one for the whole island. */
    private void helper(Player player) {
        Island i = mine(player);
        if (i == null) return;
        if (!settings.getBoolean("islands.helper")) {
            Msg.err(player, "That help is switched off here.");
            return;
        }
        Location at = player.getLocation();
        if (!covers(player.getWorld()) || at(at.getBlockX(), at.getBlockZ()) != i) {
            Msg.err(player, "Stand on your island first.");
            return;
        }
        long wait = settings.getInt("islands.helper-minutes") * 60;
        var own = player.getPersistentDataContainer();
        var world = player.getWorld().getPersistentDataContainer();
        NamespacedKey island = new NamespacedKey(plugin, helped.getKey() + "_" + i.id);
        long last = Math.max(own.getOrDefault(helped, PersistentDataType.LONG, 0L), world.getOrDefault(island, PersistentDataType.LONG, 0L));
        long left = IslandRules.helpWait(last, wait, now());
        if (left > 0) {
            Msg.err(player, "Your island had help not long ago. Try again in " + (left + 59) / 60 + " minutes.");
            return;
        }
        List<ItemStack> missing = SkillIssue.missing(player, new Location(player.getWorld(), i.x(), ModeWorlds.GROUND, i.z()));
        if (missing.isEmpty()) {
            Msg.info(player, "You still have lava, water and a tree here. Nothing to help with.");
            return;
        }
        own.set(helped, PersistentDataType.LONG, now());
        world.set(island, PersistentDataType.LONG, now());
        Inventories.giveOrDrop(player, missing);
        audit.record(player.getName(), "island-helper", String.valueOf(i.id), String.join(", ", missing.stream().map(s -> s.getType().name().toLowerCase(Locale.ROOT)).toList()));
        Msg.ok(player, "Skill issue! Here is what you need for a new generator. Keep water and lava one block apart, and don't pour water on the lava bucket's block.");
    }

    /** Ore from the generator, and a hint for who just lost their lava. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onForm(BlockFormEvent e) {
        if (e instanceof EntityBlockFormEvent || !covers(e.getBlock().getWorld())) return;
        Material now = e.getNewState().getType();
        if (now == Material.COBBLESTONE && settings.getBoolean("islands.ores")) {
            String ore = IslandRules.ore(ThreadLocalRandom.current().nextInt(1000));
            if (ore != null) e.getNewState().setType(Material.valueOf(ore));
        }
        Island i = now == Material.OBSIDIAN && settings.getBoolean("islands.helper") ? at(e.getBlock().getX(), e.getBlock().getZ()) : null;
        if (i == null || now() - hinted.getOrDefault(i.id, 0L) < HINT_SECONDS) return;
        hinted.put(i.id, now());
        for (Player p : e.getBlock().getWorld().getPlayers()) {
            if (i.members.containsKey(p.getUniqueId()) && p.getLocation().distanceSquared(e.getBlock().getLocation()) < 32 * 32) Msg.info(p, "Water turned your lava into obsidian. Was it your last? /skillissue helps you out.");
        }
    }

    /** Puts a player on the island everyone shares. */
    private void join(Player player, Island i) {
        UUID uuid = player.getUniqueId();
        if (!busy.add(uuid)) return;
        Tasks.db(plugin, db, () -> store.join(i.id, uuid, player.getName(), Integer.MAX_VALUE, now()), ok -> {
            busy.remove(uuid);
            if (!Boolean.TRUE.equals(ok) || byCell.get(i.cell) != i) {
                if (Boolean.TRUE.equals(ok)) db.async(() -> store.leave(uuid)); // the island was deleted meanwhile
                Msg.err(player, "You could not join: the island is full or gone.");
                return;
            }
            i.members.put(uuid, player.getName());
            byMember.put(uuid, i);
            tell(i, player.getName() + " joined the island.");
            if (player.isOnline()) teleports.teleport(player, home(i), "home", "your island", false, null);
        });
    }

    /** Forgets every island, so everyone starts a new one. The old blocks stay where nobody comes any more. */
    public void startOver() {
        byCell.clear();
        byMember.clear();
        invites.clear();
        db.async(store::deleteAll);
    }

    /** The starter island: grass on dirt, one bedrock block, a tree and a chest. */
    private static void build(World world, int cx, int cz) {
        int top = ModeWorlds.GROUND;
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                int far = Math.abs(x) + Math.abs(z);
                if (far > 5) continue;
                world.getBlockAt(cx + x, top, cz + z).setType(Material.GRASS_BLOCK, false);
                for (int d = 1; d <= 4 - far / 2; d++) world.getBlockAt(cx + x, top - d, cz + z).setType(Material.DIRT, false);
            }
        }
        world.getBlockAt(cx, top - 3, cz).setType(Material.BEDROCK, false);
        world.generateTree(new Location(world, cx, top + 1, cz - 2), TreeType.TREE);
        Block chest = world.getBlockAt(cx + 2, top + 1, cz);
        chest.setType(Material.CHEST);
        if (chest.getState() instanceof Chest c) {
            c.getBlockInventory().addItem(new ItemStack(Material.LAVA_BUCKET), new ItemStack(Material.ICE, 2), new ItemStack(Material.WHEAT_SEEDS, 4),
                    new ItemStack(Material.MELON_SEEDS), new ItemStack(Material.PUMPKIN_SEEDS), new ItemStack(Material.SUGAR_CANE), new ItemStack(Material.CACTUS),
                    new ItemStack(Material.RED_MUSHROOM), new ItemStack(Material.BROWN_MUSHROOM), new ItemStack(Material.BREAD, 8), new ItemStack(Material.BONE_MEAL, 8));
        }
    }

    private void visit(Player player, PlayerDirectory.Known who) {
        Island i = byMember.get(who.uuid());
        if (i == null) Msg.err(player, who.name() + " has no island.");
        else if (i.locked && !i.members.containsKey(player.getUniqueId()) && !player.hasPermission(BYPASS)) Msg.err(player, "That island is closed to visitors.");
        else teleports.teleport(player, home(i), "home", who.name() + "'s island", true, null);
    }

    private void info(Player player) {
        Location at = player.getLocation();
        Island i = covers(player.getWorld()) ? at(at.getBlockX(), at.getBlockZ()) : null;
        if (i == null) i = mine(player);
        if (i == null) return;
        Msg.info(player, "Island of " + i.ownerName() + ": level " + i.level + ", " + i.size + "x" + i.size + " blocks, "
                + (i.locked ? "closed" : "open") + " to visitors. Members: " + String.join(", ", i.members.values()) + ".");
    }

    private void invite(Player player, String[] args) {
        Island i = mineAsOwner(player);
        if (i == null) return;
        Player other = args.length == 2 ? Bukkit.getPlayerExact(args[1]) : null;
        if (other == null || other == player) Msg.info(player, "Usage: /island invite <online player>");
        else if (i.members.size() >= settings.getInt("islands.max-members")) Msg.err(player, "Your island is full.");
        else if (!invites.add(other.getUniqueId(), i.id)) Msg.err(player, other.getName() + " already has your invitation.");
        else {
            Msg.info(other, player.getName() + " invites you to their island. /island accept " + player.getName() + " (within 2 minutes)");
            Msg.ok(player, "Invited " + other.getName() + ".");
        }
    }

    private void accept(Player player, String[] args) {
        UUID uuid = player.getUniqueId();
        if (args.length != 2) {
            Msg.info(player, "Usage: /island accept <player>");
            return;
        }
        if (byMember.containsKey(uuid)) {
            Msg.err(player, "Leave your own island first.");
            return;
        }
        Lookup.player(plugin, db, directory, player, args[1], who -> {
            Island i = byMember.get(who.uuid());
            if (i == null || !invites.take(uuid, i.id)) {
                Msg.err(player, "You have no open invitation from " + who.name() + ".");
                return;
            }
            int max = (int) settings.getInt("islands.max-members");
            Tasks.db(plugin, db, () -> store.join(i.id, uuid, player.getName(), max, now()), ok -> {
                if (!Boolean.TRUE.equals(ok) || byCell.get(i.cell) != i) {
                    if (Boolean.TRUE.equals(ok)) db.async(() -> store.leave(uuid)); // the island was deleted meanwhile
                    Msg.err(player, "You could not join: the island is full or gone.");
                    return;
                }
                i.members.put(uuid, player.getName());
                byMember.put(uuid, i);
                tell(i, player.getName() + " joined the island.");
            });
        });
    }

    private void tell(Island i, String text) {
        for (UUID m : i.members.keySet()) {
            Player p = Bukkit.getPlayer(m);
            if (p != null) Msg.info(p, text);
        }
    }

    private void kick(Player player, String[] args) {
        Island i = mineAsOwner(player);
        if (i == null) return;
        UUID target = null;
        for (Map.Entry<UUID, String> m : i.members.entrySet()) if (args.length == 2 && m.getValue().equalsIgnoreCase(args[1])) target = m.getKey();
        if (target == null || target.equals(i.owner)) {
            Msg.info(player, "Usage: /island kick <member>");
            return;
        }
        tell(i, i.members.get(target) + " was removed from the island.");
        remove(i, target);
    }

    private void leave(Player player) {
        Island i = mine(player);
        if (i == null) return;
        if (i.owner.equals(player.getUniqueId())) {
            Msg.err(player, "You own this island. /island delete removes it for everyone.");
            return;
        }
        tell(i, player.getName() + " left the island.");
        remove(i, player.getUniqueId());
    }

    private void remove(Island i, UUID member) {
        i.members.remove(member);
        byMember.remove(member);
        db.async(() -> store.leave(member));
    }

    private void delete(Player player) {
        Island i = mineAsOwner(player);
        if (i == null) return;
        if (!confirm.check(player.getUniqueId(), "delete " + i.id)) {
            Msg.info(player, "This removes your island and everything on it for all " + i.members.size() + " members. It cannot be undone. Type it again within 30 seconds to confirm.");
            return;
        }
        wipe(i, player);
    }

    private void wipe(Island i, CommandSender by) {
        World world = world();
        if (world == null) return;
        tell(i, "The island of " + i.ownerName() + " was deleted.");
        byCell.remove(i.cell);
        for (UUID m : i.members.keySet()) byMember.remove(m);
        db.async(() -> store.delete(i.id, now()));
        int half = i.size / 2;
        Location spawn = Bukkit.getWorlds().get(0).getSpawnLocation();
        for (Player p : world.getPlayers()) {
            if (Grid.within(p.getLocation().getBlockX(), p.getLocation().getBlockZ(), i.x(), i.z(), i.size)) p.teleport(spawn);
        }
        jobs.columns(world, i.x() - half, i.z() - half, i.x() + half - 1, i.z() + half - 1, (x, y, z) -> Material.AIR, () -> Msg.ok(by, "The island is gone."));
    }

    private void upgrade(Player player) {
        Island i = mine(player);
        if (i == null) return;
        int next = IslandRules.nextSize(i.size, (int) settings.getInt("islands.upgrade-step"), (int) settings.getInt("islands.max-size"));
        if (next == i.size) {
            Msg.err(player, "Your island already has the largest size (" + i.size + "x" + i.size + ").");
            return;
        }
        long cents = IslandRules.upgradeCents(settings.getInt("islands.upgrade-cost"), i.upgrades);
        if (cents > 0 && noMoney(player)) {
            Msg.err(player, "Upgrades cost money, and the economy is off here.");
            return;
        }
        String price = Money.format(cents, config.currencySymbol());
        if (!confirm.check(player.getUniqueId(), "upgrade " + i.id + " " + i.upgrades)) {
            Msg.info(player, "Growing from " + i.size + " to " + next + " blocks costs " + price + ". Type it again within 30 seconds to buy.");
            return;
        }
        int from = i.upgrades;
        Tasks.db(plugin, db, () -> store.upgrade(i.id, from, next, player.getUniqueId(), cents), r -> {
            if (r == null) Msg.err(player, "Could not upgrade (database error). Nothing was taken.");
            else if (r == IslandStore.Upgrade.NO_MONEY) Msg.err(player, "You need " + price + " for that.");
            else if (r != IslandStore.Upgrade.OK) Msg.err(player, "Someone just upgraded the island. Nothing was taken.");
            else {
                i.size = next;
                i.upgrades = from + 1;
                tell(i, "The island is now " + next + "x" + next + " blocks.");
            }
        });
    }

    /** Counts the valuable blocks: chunks are copied a few per tick, counting happens off the main thread. */
    private void level(Player player) {
        Island i = mine(player);
        World world = world();
        if (i == null || world == null) return;
        long wait = i.counted + LEVEL_WAIT_SECONDS - now();
        if (wait > 0) {
            Msg.info(player, "Island level: " + i.level + ". You can count again in " + wait + " seconds.");
            return;
        }
        i.counted = now();
        int half = i.size / 2;
        int minX = i.x() - half;
        int minZ = i.z() - half;
        int max = i.size;
        Map<Material, Integer> values = new HashMap<>();
        rules.values().forEach((name, points) -> values.put(Material.matchMaterial(name), points));
        Deque<int[]> chunks = new ArrayDeque<>();
        for (int cx = minX >> 4; cx <= (minX + max - 1) >> 4; cx++) for (int cz = minZ >> 4; cz <= (minZ + max - 1) >> 4; cz++) chunks.add(new int[] {cx, cz});
        List<ChunkSnapshot> copies = new ArrayList<>();
        Msg.info(player, "Counting your island...");
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            for (int n = 0; n < 4 && !chunks.isEmpty(); n++) {
                int[] c = chunks.poll();
                if (world.isChunkGenerated(c[0], c[1])) copies.add(world.getChunkAt(c[0], c[1]).getChunkSnapshot());
            }
            if (!chunks.isEmpty()) return;
            task.cancel();
            int bottom = world.getMinHeight();
            int top = world.getMaxHeight();
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                long points = 0;
                for (ChunkSnapshot c : copies) {
                    for (int x = 0; x < 16; x++) {
                        for (int z = 0; z < 16; z++) {
                            int wx = c.getX() * 16 + x;
                            int wz = c.getZ() * 16 + z;
                            if (wx < minX || wx >= minX + max || wz < minZ || wz >= minZ + max) continue;
                            for (int y = bottom; y < top; y++) {
                                if (c.isSectionEmpty((y - bottom) >> 4)) {
                                    y |= 15;
                                    continue;
                                }
                                points += values.getOrDefault(c.getBlockType(x, y, z), 0);
                            }
                        }
                    }
                }
                long level = IslandRules.level(points);
                store.setLevel(i.id, level);
                Tasks.sync(plugin, () -> {
                    i.level = level;
                    tell(i, "The island is level " + level + ".");
                });
            });
        }, 1L, 1L);
    }

    private void top(CommandSender sender) {
        Tasks.db(plugin, db, () -> store.top(10), rows -> {
            if (rows == null) Msg.err(sender, "Could not load the list (database error).");
            else if (rows.isEmpty()) Msg.info(sender, "There are no islands yet.");
            else {
                Msg.raw(sender, "§6Highest islands");
                int n = 0;
                for (IslandStore.Top t : rows) Msg.raw(sender, "§7" + ++n + ". §f" + t.owner() + " §7- level §a" + t.level());
            }
        });
    }

    private void challenges(Player player) {
        Island i = mine(player);
        if (i == null) return;
        if (rules.challenges().isEmpty()) {
            Msg.info(player, "This server has no island challenges.");
            return;
        }
        Tasks.db(plugin, db, () -> store.challengesDone(i.id), done -> {
            if (done == null) {
                Msg.err(player, "Could not load the challenges (database error).");
                return;
            }
            Msg.raw(player, "§6Island challenges §7- hand items in with /island complete <id>");
            for (IslandRules.Challenge c : rules.challenges().values()) {
                String text = c.count() + " " + RewardSpec.pretty(c.material()) + " for " + c.reward().describe(config.currencySymbol());
                Msg.raw(player, done.containsKey(c.id()) ? "§a✔ " + c.id() + " §7- done by " + done.get(c.id()) : "§e" + c.id() + " §7- " + text);
            }
        });
    }

    private void complete(Player player, String[] args) {
        Island i = mine(player);
        if (i == null) return;
        IslandRules.Challenge c = args.length == 2 ? rules.challenges().get(args[1].toLowerCase(Locale.ROOT)) : null;
        if (c == null) {
            Msg.err(player, "Choose one from /island challenges.");
            return;
        }
        if (c.reward().type() == RewardSpec.Type.MONEY && noMoney(player)) {
            Msg.err(player, "This challenge pays money, and the economy is off here.");
            return;
        }
        UUID uuid = player.getUniqueId();
        if (!busy.add(uuid)) return;
        ItemStack wanted = new ItemStack(Material.matchMaterial(c.material()));
        if (!player.getInventory().containsAtLeast(wanted, c.count())) {
            busy.remove(uuid);
            Msg.err(player, "You need " + c.count() + " " + RewardSpec.pretty(c.material()) + " (plain items) in your inventory.");
            return;
        }
        List<ItemStack> taken = new ArrayList<>();
        for (int left = c.count(); left > 0; left -= wanted.getMaxStackSize()) taken.add(new ItemStack(wanted.getType(), Math.min(left, wanted.getMaxStackSize())));
        player.getInventory().removeItem(taken.stream().map(ItemStack::clone).toArray(ItemStack[]::new));
        Tasks.db(plugin, db, () -> store.complete(i.id, c.id(), uuid, player.getName(), c.reward(), progression, now()), ok -> {
            busy.remove(uuid);
            if (Boolean.TRUE.equals(ok)) {
                tell(i, player.getName() + " finished the challenge " + c.id() + ": " + c.reward().describe(config.currencySymbol()) + ".");
                if (c.reward().type() == RewardSpec.Type.ITEM && player.isOnline()) deliveries.collect(player, false);
                return;
            }
            // Items go back through the delivery box when the player has left meanwhile.
            if (player.isOnline()) Inventories.giveOrDrop(player, taken);
            else db.async(() -> deliveries.store().add(uuid, com.mcserver.discordbot.game.progress.DeliveryStore.plain(c.material(), c.count()), "Island challenge refund", now()));
            Msg.err(player, ok == null ? "That did not work (your balance may be full, or a database error). You got your items back."
                    : "Your island already did that challenge. You got your items back.");
        });
    }

    private void admin(CommandSender sender, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            Msg.err(sender, "You don't have permission.");
            return;
        }
        String sub = args.length < 2 ? "" : args[1].toLowerCase(Locale.ROOT);
        if (sub.equals("createworld")) {
            if (!confirm.check(sender.getName(), "createworld")) {
                Msg.info(sender, "This makes a new empty world for islands. The server pauses for a few seconds. Type it again within 30 seconds to confirm.");
                return;
            }
            String problem = layout != null ? "That world already exists." : makeWorld(sender.getName());
            if (problem != null) {
                Msg.err(sender, problem);
                return;
            }
            Msg.ok(sender, "The island world is ready. Players start with /island create.");
        } else if (sub.equals("delete") && args.length == 3 && loaded) {
            Lookup.player(plugin, db, directory, sender, args[2], who -> {
                Island i = byMember.get(who.uuid());
                if (i == null) Msg.err(sender, who.name() + " has no island.");
                else if (!confirm.check(sender.getName(), "delete " + i.id)) {
                    Msg.info(sender, "This removes the island of " + i.ownerName() + " and everything on it. It cannot be undone. Type it again within 30 seconds to confirm.");
                } else {
                    audit.record(sender.getName(), "island-delete", i.ownerName(), "island " + i.id + ", " + i.members.size() + " members");
                    wipe(i, sender);
                }
            });
        } else {
            Msg.info(sender, "/island admin createworld | delete <player>");
        }
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            out.addAll(List.of("create", "home", "sethome", "info", "visit", "invite", "accept", "kick", "leave", "lock", "unlock", "upgrade", "level", "top",
                    "challenges", "complete", "delete"));
            if (sender.hasPermission(ADMIN)) out.add("admin");
        } else if (args.length == 2) {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "visit", "invite", "accept", "kick" -> out.addAll(Lookup.onlineNames());
                case "complete" -> out.addAll(rules.challenges().keySet());
                case "admin" -> { if (sender.hasPermission(ADMIN)) out.addAll(List.of("createworld", "delete")); }
                default -> { }
            }
        }
        return Lookup.matching(out, args);
    }
}
