package com.mcserver.discordbot.game.claim;

import com.mcserver.discordbot.api.LandGuard;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.hook.Outside;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;

/**
 * The {@code claims} module: chunk claims with trust and flags. {@code /claim}, {@code /unclaim}, {@code /trust},
 * {@code /untrust}, {@code /claims} and {@code /claimflag <pvp|explosions|containers> <on|off>}. Inside a claim only the
 * owner and players they trust may break, place, use buckets or open containers; explosions do not break blocks and
 * players cannot hurt each other unless the owner turned the flag on. Staff with {@value #BYPASS} ignore claims;
 * with {@value #ADMIN} they may remove anyone's claim, which is audited.
 *
 * <p>Claims are loaded into memory when the module starts and written through to SQLite. Switched off, nothing is
 * protected and every claim is kept for when it is switched on.
 */
public final class ClaimModule implements CommandExecutor, TabCompleter, Listener {

    public static final String BYPASS = "minecord.claims.bypass";
    public static final String ADMIN = "minecord.claims.admin";
    public static final String UNLIMITED = "minecord.claims.unlimited";

    private final Plugin plugin;
    private final Database db;
    private final SettingsService settings;
    private final ClaimStore store;
    private final PlayerDirectory directory;
    private final AuditLog audit;
    private final Outside outside;
    /** Asks other plugins through the API's claim event. */
    private volatile BiPredicate<Player, Chunk> mayClaim = (player, chunk) -> true;
    private final Map<String, ClaimStore.Claim> claims = new ConcurrentHashMap<>();
    private final Map<UUID, Set<UUID>> trust = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastWarning = new ConcurrentHashMap<>();
    private volatile boolean loaded;

    public ClaimModule(Plugin plugin, Database db, SettingsService settings, ClaimStore store, PlayerDirectory directory, AuditLog audit, Outside outside) {
        this.outside = outside;
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        this.store = store;
        this.directory = directory;
        this.audit = audit;
    }

    /**
     * Module start: reads every claim. Until the read finishes, protected actions are refused for everyone without
     * bypass, so nothing slips through while claims are loading.
     */
    public void start() {
        loaded = false;
        Tasks.db(plugin, db, () -> new Object[] {store.all(), store.trust()}, data -> {
            if (data == null) {
                plugin.getLogger().warning("Claims could not be loaded; claimed land stays locked until /minecord reload.");
                return;
            }
            claims.clear();
            trust.clear();
            @SuppressWarnings("unchecked") List<ClaimStore.Claim> all = (List<ClaimStore.Claim>) data[0];
            for (ClaimStore.Claim c : all) claims.put(c.key(), c);
            @SuppressWarnings("unchecked") Map<UUID, Set<UUID>> t = (Map<UUID, Set<UUID>>) data[1];
            for (Map.Entry<UUID, Set<UUID>> e : t.entrySet()) {
                Set<UUID> set = ConcurrentHashMap.newKeySet();
                set.addAll(e.getValue());
                trust.put(e.getKey(), set);
            }
            loaded = true;
        });
    }

    public void stop() {
        claims.clear();
        trust.clear();
        lastWarning.clear();
        loaded = false;
    }

    public void mayClaim(BiPredicate<Player, Chunk> asked) {
        this.mayClaim = asked;
    }

    /** Who owns the chunk, or null. */
    public UUID ownerAt(Location at) {
        ClaimStore.Claim c = claims.get(ClaimRules.key(at.getWorld().getName(), at.getBlockX() >> 4, at.getBlockZ() >> 4));
        return c == null ? null : c.owner();
    }

    private ClaimStore.Claim at(Block block) {
        return claims.get(ClaimRules.key(block.getWorld().getName(), block.getX() >> 4, block.getZ() >> 4));
    }

    private boolean mayBuild(Player p, Block block) {
        if (p.hasPermission(BYPASS)) return true;
        if (!loaded) return false;
        ClaimStore.Claim c = at(block);
        return c == null || ClaimRules.mayBuild(c.owner(), trust.get(c.owner()), p.getUniqueId(), false);
    }

    private void deny(Player p, Block block) {
        long now = System.currentTimeMillis();
        Long last = lastWarning.get(p.getUniqueId());
        if (last != null && now - last < 2000) return;
        lastWarning.put(p.getUniqueId(), now);
        ClaimStore.Claim c = loaded ? at(block) : null;
        Msg.err(p, c == null ? "Claims are still loading; try again in a moment." : "This land belongs to " + c.ownerName() + ".");
    }

    // ---- commands ------------------------------------------------------------------------------------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can use claims.");
            return true;
        }
        if (!loaded) {
            Msg.err(sender, "Claims are still loading; try again in a moment.");
            return true;
        }
        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "claim" -> claim(player);
            case "unclaim" -> unclaim(player);
            case "trust" -> trust(player, args, true);
            case "untrust" -> trust(player, args, false);
            case "claims" -> info(player);
            case "claimflag" -> flag(player, args);
            default -> Msg.err(sender, "Unknown command.");
        }
        return true;
    }

    private void claim(Player player) {
        Chunk chunk = player.getLocation().getChunk();
        String world = chunk.getWorld().getName();
        for (String blocked : settings.get("claims.blocked-worlds").split(",")) {
            if (!blocked.isBlank() && blocked.strip().equalsIgnoreCase(world)) {
                Msg.err(player, "Land cannot be claimed in this world.");
                return;
            }
        }
        if (com.mcserver.discordbot.game.mode.ModeWorlds.reserved(world)) {
            Msg.err(player, "Land cannot be claimed in this world.");
            return;
        }
        String key = ClaimRules.key(world, chunk.getX(), chunk.getZ());
        ClaimStore.Claim existing = claims.get(key);
        if (existing != null) {
            Msg.err(player, existing.owner().equals(player.getUniqueId()) ? "You already own this chunk." : "This chunk belongs to " + existing.ownerName() + ".");
            return;
        }
        if (!outside.allows(player, player.getLocation(), LandGuard.Use.CLAIM) || !mayClaim.test(player, chunk)) {
            Msg.err(player, "This land is protected and cannot be claimed.");
            return;
        }
        int owned = owned(player.getUniqueId()).size();
        long max = settings.getInt("claims.max-chunks");
        if (!ClaimRules.underLimit(owned, max, player.hasPermission(UNLIMITED))) {
            Msg.err(player, "You own " + owned + " chunks, the most you may claim (" + max + ").");
            return;
        }
        Set<String> flags = owned(player.getUniqueId()).stream().findFirst().map(ClaimStore.Claim::flags).orElse(new TreeSet<>());
        ClaimStore.Claim c = new ClaimStore.Claim(world, chunk.getX(), chunk.getZ(), player.getUniqueId(), player.getName(), flags);
        claims.put(key, c);
        long now = Instant.now().getEpochSecond();
        Tasks.db(plugin, db, () -> store.add(c, now), ok -> {
            if (!Boolean.TRUE.equals(ok)) {
                claims.remove(key, c);
                Msg.err(player, "Could not claim this chunk (it may have just been claimed). Nothing was changed.");
                return;
            }
            Msg.ok(player, "You claimed this chunk (" + (owned + 1) + (max < 0 ? "" : " of " + max) + "). /trust <player> lets friends build.");
        });
    }

    private void unclaim(Player player) {
        Chunk chunk = player.getLocation().getChunk();
        String key = ClaimRules.key(chunk.getWorld().getName(), chunk.getX(), chunk.getZ());
        ClaimStore.Claim c = claims.get(key);
        if (c == null) {
            Msg.err(player, "This chunk is not claimed.");
            return;
        }
        boolean mine = c.owner().equals(player.getUniqueId());
        if (!mine && !player.hasPermission(ADMIN)) {
            Msg.err(player, "This chunk belongs to " + c.ownerName() + ".");
            return;
        }
        claims.remove(key);
        db.async(() -> store.remove(c.world(), c.cx(), c.cz()));
        if (!mine) audit.record(player.getName(), "claim-remove", c.ownerName(), c.world() + " chunk " + c.cx() + "," + c.cz());
        Msg.ok(player, mine ? "You no longer own this chunk." : "Removed " + c.ownerName() + "'s claim on this chunk.");
    }

    private void trust(Player player, String[] args, boolean add) {
        if (args.length == 0) {
            Msg.info(player, "Usage: /" + (add ? "trust" : "untrust") + " <player>");
            return;
        }
        String name = args[0];
        Player online = Bukkit.getPlayerExact(name);
        Tasks.db(plugin, db, () -> online != null ? new PlayerDirectory.Known(online.getUniqueId(), online.getName()) : directory.find(name), who -> {
            if (who == null) {
                Msg.err(player, "No player called " + name + " has been here.");
                return;
            }
            if (who.uuid().equals(player.getUniqueId())) {
                Msg.err(player, "You always have access to your own land.");
                return;
            }
            UUID owner = player.getUniqueId();
            Set<UUID> set = trust.computeIfAbsent(owner, k -> ConcurrentHashMap.newKeySet());
            if (add) {
                set.add(who.uuid());
                db.async(() -> store.trust(owner, who.uuid(), who.name()));
                Msg.ok(player, who.name() + " may now build and open containers on all your claims.");
            } else {
                set.remove(who.uuid());
                db.async(() -> store.untrust(owner, who.uuid()));
                Msg.ok(player, who.name() + " no longer has access to your claims.");
            }
        });
    }

    private void info(Player player) {
        Block here = player.getLocation().getBlock();
        ClaimStore.Claim c = at(here);
        Msg.info(player, c == null ? "This chunk is not claimed. /claim takes it." : "This chunk belongs to " + c.ownerName()
                + (c.flags().isEmpty() ? "." : " (on: " + String.join(", ", c.flags()) + ")."));
        List<ClaimStore.Claim> mine = owned(player.getUniqueId());
        long max = settings.getInt("claims.max-chunks");
        UUID id = player.getUniqueId();
        Tasks.db(plugin, db, () -> store.trustedNames(id), names -> {
            Msg.info(player, "You own " + mine.size() + (max < 0 ? "" : " of " + max) + " chunks. Trusted: "
                    + (names == null || names.isEmpty() ? "nobody" : String.join(", ", names)) + ".");
        });
    }

    private void flag(Player player, String[] args) {
        if (args.length < 2 || !ClaimRules.FLAGS.contains(args[0].toLowerCase(Locale.ROOT))
                || !(args[1].equalsIgnoreCase("on") || args[1].equalsIgnoreCase("off"))) {
            Msg.info(player, "Usage: /claimflag <pvp|explosions|containers> <on|off>  (applies to all your claims)");
            return;
        }
        List<ClaimStore.Claim> mine = owned(player.getUniqueId());
        if (mine.isEmpty()) {
            Msg.err(player, "You have no claims.");
            return;
        }
        String flag = args[0].toLowerCase(Locale.ROOT);
        boolean on = args[1].equalsIgnoreCase("on");
        Set<String> flags = new TreeSet<>(mine.get(0).flags());
        if (on) flags.add(flag);
        else flags.remove(flag);
        for (ClaimStore.Claim c : mine) {
            claims.put(c.key(), new ClaimStore.Claim(c.world(), c.cx(), c.cz(), c.owner(), c.ownerName(), flags));
        }
        UUID owner = player.getUniqueId();
        db.async(() -> store.setFlags(owner, flags));
        Msg.ok(player, "Flag " + flag + " is now " + (on ? "on" : "off") + " on all your claims.");
    }

    private List<ClaimStore.Claim> owned(UUID owner) {
        List<ClaimStore.Claim> out = new ArrayList<>();
        for (ClaimStore.Claim c : claims.values()) if (c.owner().equals(owner)) out.add(c);
        return out;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        String typed = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        List<String> options = new ArrayList<>();
        if (name.equals("claimflag")) {
            if (args.length == 1) options.addAll(ClaimRules.FLAGS);
            else if (args.length == 2) options.addAll(List.of("on", "off"));
        } else if ((name.equals("trust") || name.equals("untrust")) && args.length == 1) {
            for (Player p : Bukkit.getOnlinePlayers()) options.add(p.getName());
        }
        return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }

    // ---- protection ----------------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (!mayBuild(event.getPlayer(), event.getBlock())) {
            event.setCancelled(true);
            deny(event.getPlayer(), event.getBlock());
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!mayBuild(event.getPlayer(), event.getBlock())) {
            event.setCancelled(true);
            deny(event.getPlayer(), event.getBlock());
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        if (!mayBuild(event.getPlayer(), event.getBlock())) {
            event.setCancelled(true);
            deny(event.getPlayer(), event.getBlock());
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent event) {
        if (!mayBuild(event.getPlayer(), event.getBlock())) {
            event.setCancelled(true);
            deny(event.getPlayer(), event.getBlock());
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (block == null || event.getAction() != Action.RIGHT_CLICK_BLOCK || !(block.getState() instanceof Container)) return;
        if (event.useInteractedBlock() == org.bukkit.event.Event.Result.DENY) return; // nothing opens anyway, for example at a chest shop
        Player p = event.getPlayer();
        if (p.hasPermission(BYPASS)) return;
        ClaimStore.Claim c = loaded ? at(block) : null;
        boolean ok = loaded && (c == null || ClaimRules.mayOpen(c.owner(), trust.get(c.owner()), c.flags(), p.getUniqueId(), false));
        if (!ok) {
            event.setCancelled(true);
            deny(p, block);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(this::protectedFromExplosion);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(this::protectedFromExplosion);
    }

    private boolean protectedFromExplosion(Block b) {
        ClaimStore.Claim c = at(b);
        return c != null && !c.flags().contains("explosions");
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPvp(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        Player attacker = attacker(event.getDamager());
        if (attacker == null || attacker == victim) return;
        ClaimStore.Claim c = at(victim.getLocation().getBlock());
        if (c != null && !c.flags().contains("pvp")) event.setCancelled(true);
    }

    private static Player attacker(Entity damager) {
        if (damager instanceof Player p) return p;
        if (damager instanceof Projectile proj && proj.getShooter() instanceof Player p) return p;
        return null;
    }

    /** For tests and other modules: chunk keys currently claimed. */
    Set<String> keys() {
        return new HashSet<>(claims.keySet());
    }
}
