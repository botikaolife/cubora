package com.mcserver.discordbot.game.sheep;

import com.mcserver.discordbot.compat.ServerCompat;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.DyeColor;
import org.bukkit.EntityEffect;
import org.bukkit.GameMode;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Sheep;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * The {@code sheep} module: hide among the sheep, {@code /sheep}. A flock of sheep grazes around where the round was
 * started, and all players but the seekers look exactly like one of them. Seekers have a few wrong guesses.
 *
 * <p>A disguise is a sheep without a mind that goes wherever its player goes, while the player is hidden from the
 * others. Nothing is taken from anyone, and nothing is saved: the sheep vanish with the round, and speed and blindness
 * end with it. One round at a time. Main thread only.
 */
public final class SheepModule implements Listener, CommandExecutor, TabCompleter {

    public static final String USE = "cubora.sheep";
    public static final String MANAGE = "cubora.sheep.manage";

    private static final String TAG = "cubora_sheep";
    private static final NamespacedKey SLOW = new NamespacedKey("cubora", "sheep");
    private static final UUID SLOW_ID = UUID.nameUUIDFromBytes("cubora:sheep".getBytes(StandardCharsets.UTF_8));
    /** A sheep strolls; a player walks much faster. */
    private static final double SHEEP_PACE = -0.55;
    private static final int TICKS = 20;

    private final class Round {
        final Location middle;
        final int radius;
        final Flock flock;
        final List<Sheep> decoys = new ArrayList<>();
        final Map<UUID, Sheep> disguises = new HashMap<>();
        int waiting;
        int left;

        Round(Location middle, int radius, Flock flock) {
            this.middle = middle;
            this.radius = radius;
            this.flock = flock;
        }
    }

    private final Plugin plugin;
    private final SettingsService settings;
    private final AuditLog audit;
    private final Function<Player, String> busy;
    private final Random random = new Random();
    private final Set<UUID> joined = new LinkedHashSet<>();
    private Round round;
    private BukkitTask everyTick;
    private int ticks;

    /** @param busy why a player can't play right now, or null */
    public SheepModule(Plugin plugin, SettingsService settings, AuditLog audit, Function<Player, String> busy) {
        this.plugin = plugin;
        this.settings = settings;
        this.audit = audit;
        this.busy = busy;
    }

    public void start() {
        everyTick = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1, 1);
    }

    public void stop() {
        if (everyTick != null) everyTick.cancel();
        everyTick = null;
        finish(null);
        joined.clear();
    }

    /** True while the player is a sheep or a seeker in a running round. */
    public boolean playing(Player p) {
        return round != null && (round.flock.isSheep(p.getUniqueId()) || round.flock.isSeeker(p.getUniqueId()));
    }

    private boolean disguised(Player p) {
        return round != null && round.disguises.containsKey(p.getUniqueId());
    }

    // ---- the round

    private void begin(Player by, int seekers) {
        List<UUID> in = new ArrayList<>();
        for (UUID u : joined) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && !p.isDead() && p.getWorld() == by.getWorld() && p.getGameMode() != GameMode.SPECTATOR && busy.apply(p) == null) in.add(u);
        }
        if (in.size() < 2) {
            Msg.err(by, "It takes two players who did /sheep join and are in this world.");
            return;
        }
        Round r = new Round(by.getLocation(), (int) settings.getInt("sheep.radius"),
                new Flock(in, seekers, (int) settings.getInt("sheep.guesses"), random));
        r.waiting = (int) settings.getInt("sheep.head-start");
        r.left = (int) settings.getInt("sheep.minutes") * 60;
        round = r;
        ticks = 0;
        for (int i = 0; i < settings.getInt("sheep.flock"); i++) r.decoys.add(spawn(spot(r)));
        for (UUID u : r.flock.sheep()) {
            Player p = Bukkit.getPlayer(u);
            p.leaveVehicle();
            p.teleport(spot(r));
            Sheep body = spawn(p.getLocation());
            body.setAI(false);
            r.disguises.put(u, body);
            p.hideEntity(plugin, body); // nobody wants to look at the inside of their own wool
            for (Player other : Bukkit.getOnlinePlayers()) if (other != p) other.hidePlayer(plugin, p);
            slow(p, true);
            title(p, "§fYou are a sheep", "§7Sneak to graze, press F to baa. Don't get caught.");
            Msg.info(p, "You are a sheep. Act like the others! Sneak to graze, press F (swap hands) to baa.");
        }
        for (UUID u : r.flock.seekers()) {
            Player p = Bukkit.getPlayer(u);
            p.leaveVehicle();
            p.teleport(r.middle);
            p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, r.waiting * TICKS, 0, false, false));
            title(p, "§cYou look for them", "§7Hit the sheep that are players.");
        }
        tell("§fHide among the sheep §7has started. " + r.flock.sheep().size() + " hide, " + r.flock.seekers().size() + " look.");
    }

    private Sheep spawn(Location at) {
        Sheep s = (Sheep) at.getWorld().spawnEntity(at, EntityType.SHEEP);
        s.setAdult();
        s.setColor(DyeColor.WHITE);
        s.setPersistent(false);
        s.setRemoveWhenFarAway(false);
        s.setCollidable(false);
        s.addScoreboardTag(TAG);
        return s;
    }

    /** A place to stand within the field, near the height of the middle; the middle itself when none is found. */
    private Location spot(Round r) {
        World w = r.middle.getWorld();
        for (int tries = 0; tries < 30; tries++) {
            int x = r.middle.getBlockX() + random.nextInt(r.radius * 2 + 1) - r.radius;
            int z = r.middle.getBlockZ() + random.nextInt(r.radius * 2 + 1) - r.radius;
            var ground = w.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
            if (ground.getType().isSolid() && Math.abs(ground.getY() - r.middle.getBlockY()) <= 6) {
                return new Location(w, x + 0.5, ground.getY() + 1, z + 0.5, random.nextInt(360), 0);
            }
        }
        return r.middle.clone();
    }

    private void tick() {
        Round r = round;
        if (r == null) return;
        r.disguises.forEach((u, body) -> {
            Player p = Bukkit.getPlayer(u);
            if (p == null) return;
            Location at = p.getLocation();
            at.setPitch(0);
            if (at.getWorld() == body.getWorld()) body.teleport(at);
        });
        if (++ticks % TICKS != 0) return;
        second(r);
    }

    private void second(Round r) {
        for (UUID u : everyoneIn(r)) {
            Player p = Bukkit.getPlayer(u);
            // Leaving the field, also to another world, is giving up.
            if (p == null || p.getWorld() != r.middle.getWorld() || p.getLocation().distanceSquared(r.middle) > Math.pow(r.radius * 2 + 8, 2)) {
                leave(u, "left the field");
                if (round != r) return;
            } else if (r.flock.isSheep(u)) {
                p.setSprinting(false);
                hint(p, "§7Sneak: graze §8| §7F: baa §8| §f" + clock(r.left));
            } else {
                hint(p, r.waiting > 0 ? "§7The sheep are hiding: §f" + r.waiting : "§7Hidden sheep: §f" + r.flock.sheep().size() + " §8| §f" + clock(r.left));
            }
        }
        // Whoever strays comes back; now and then one of the flock stops to graze or says something.
        for (Sheep s : r.decoys) {
            if (!s.isValid()) continue;
            if (s.getLocation().distanceSquared(r.middle) > r.radius * r.radius) s.getPathfinder().moveTo(r.middle);
            else if (random.nextInt(12) == 0) s.getPathfinder().moveTo(spot(r));
            if (random.nextInt(15) == 0) s.playEffect(EntityEffect.SHEEP_EAT);
            if (random.nextInt(40) == 0) baa(s);
        }
        if (r.waiting > 0) r.waiting--;
        else if (r.left-- <= 0) finish("Time is up. §fThe sheep win!");
    }

    private static String clock(int seconds) {
        return Math.max(0, seconds) / 60 + ":" + String.format("%02d", Math.max(0, seconds) % 60);
    }

    private static void baa(Sheep s) {
        s.getWorld().playSound(s.getLocation(), "entity.sheep.ambient", SoundCategory.NEUTRAL, 1f, 1f);
    }

    private static List<UUID> everyoneIn(Round r) {
        List<UUID> out = new ArrayList<>(r.flock.sheep());
        out.addAll(r.flock.seekers());
        return out;
    }

    /** Takes off the disguise and gives back what the round changed. */
    private void release(Round r, UUID u) {
        Sheep body = r.disguises.remove(u);
        Player p = Bukkit.getPlayer(u);
        if (body != null) body.remove();
        if (p == null) return;
        if (body != null) {
            for (Player other : Bukkit.getOnlinePlayers()) if (other != p) other.showPlayer(plugin, p);
            slow(p, false);
        } else {
            p.removePotionEffect(PotionEffectType.BLINDNESS);
        }
    }

    private void leave(UUID u, String why) {
        Round r = round;
        if (r == null || !r.flock.isSheep(u) && !r.flock.isSeeker(u)) return;
        release(r, u);
        r.flock.out(u);
        Player p = Bukkit.getPlayer(u);
        if (p != null) tell("§f" + p.getName() + " §7" + why + ".");
        decide();
    }

    private void decide() {
        if (round == null) return;
        Flock.End end = round.flock.end();
        if (end == Flock.End.SEEKERS_WIN) finish("Every hidden sheep was found. §fThe seekers win!");
        else if (end == Flock.End.SHEEP_WIN) finish("Nobody is left to look. §fThe sheep win!");
    }

    private void finish(String how) {
        Round r = round;
        if (r == null) return;
        if (how != null) tell(how);
        for (UUID u : everyoneIn(r)) release(r, u);
        for (UUID u : List.copyOf(r.disguises.keySet())) release(r, u);
        r.decoys.forEach(Entity::remove);
        round = null;
    }

    private void tell(String text) {
        Set<UUID> to = new LinkedHashSet<>(joined);
        if (round != null) to.addAll(everyoneIn(round));
        for (UUID u : to) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) Msg.info(p, text);
        }
    }

    private static void title(Player p, String big, String small) {
        var text = LegacyComponentSerializer.legacySection();
        p.showTitle(Title.title(text.deserialize(Msg.tr(p, big)), text.deserialize(Msg.tr(p, small))));
    }

    private static void hint(Player p, String line) {
        p.sendActionBar(LegacyComponentSerializer.legacySection().deserialize(Msg.tr(p, line)));
    }

    /** Never written to the player file, so a crash can't leave anyone slow. */
    private static void slow(Player p, boolean on) {
        var speed = ServerCompat.attribute("movement_speed");
        AttributeInstance a = speed == null ? null : p.getAttribute(speed);
        if (a == null) return;
        ServerCompat.removeModifier(a, SLOW);
        if (on) a.addTransientModifier(ServerCompat.modifier(SLOW, SLOW_ID, SHEEP_PACE, AttributeModifier.Operation.MULTIPLY_SCALAR_1));
    }

    // ---- what happens during a round

    @EventHandler(priority = EventPriority.LOW)
    public void onHit(EntityDamageByEntityEvent e) {
        Round r = round;
        if (r == null || !e.getEntity().getScoreboardTags().contains(TAG)) return;
        e.setCancelled(true);
        if (!(e.getDamager() instanceof Player seeker) || !r.flock.isSeeker(seeker.getUniqueId()) || r.waiting > 0) return;
        for (Map.Entry<UUID, Sheep> one : r.disguises.entrySet()) {
            if (!one.getValue().equals(e.getEntity())) continue;
            UUID found = one.getKey();
            release(r, found);
            r.flock.out(found);
            Player p = Bukkit.getPlayer(found);
            if (p != null) p.getWorld().playSound(p.getLocation(), "entity.sheep.hurt", SoundCategory.NEUTRAL, 1f, 1f);
            tell("§f" + seeker.getName() + " §afound §f" + (p == null ? "a sheep" : p.getName()) + "§a!");
            decide();
            return;
        }
        if (!(e.getEntity() instanceof Sheep real) || !r.decoys.remove(real)) return;
        real.getWorld().playSound(real.getLocation(), "entity.sheep.hurt", SoundCategory.NEUTRAL, 1f, 1f);
        real.remove();
        int left = r.flock.missed(seeker.getUniqueId());
        if (left > 0) Msg.err(seeker, "That was a real sheep. Wrong guesses left: " + left);
        else {
            seeker.removePotionEffect(PotionEffectType.BLINDNESS);
            tell("§f" + seeker.getName() + " §7hit too many real sheep and is out.");
            decide();
        }
    }

    /** Nobody gets hurt in a round, and the flock neither. */
    @EventHandler(priority = EventPriority.LOW)
    public void onDamage(EntityDamageEvent e) {
        if (e instanceof EntityDamageByEntityEvent) {
            if (e.getEntity() instanceof Player p && playing(p)) e.setCancelled(true);
        } else if (e.getEntity().getScoreboardTags().contains(TAG) || e.getEntity() instanceof Player p && playing(p)) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onSneak(PlayerToggleSneakEvent e) {
        if (!e.isSneaking() || !disguised(e.getPlayer())) return;
        round.disguises.get(e.getPlayer().getUniqueId()).playEffect(EntityEffect.SHEEP_EAT);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (!disguised(e.getPlayer())) return;
        e.setCancelled(true);
        baa(round.disguises.get(e.getPlayer().getUniqueId()));
    }

    /** A hidden player does nothing that others could see. */
    private void quiet(Cancellable e, Entity who) {
        if (who instanceof Player p && disguised(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onDrop(PlayerDropItemEvent e) {
        quiet(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onPickup(EntityPickupItemEvent e) {
        quiet(e, e.getEntity());
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onUse(PlayerInteractEvent e) {
        quiet(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onBreak(BlockBreakEvent e) {
        if (playing(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onPlace(BlockPlaceEvent e) {
        if (playing(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onFeed(PlayerInteractEntityEvent e) {
        if (e.getRightClicked().getScoreboardTags().contains(TAG)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onShear(PlayerShearEntityEvent e) {
        if (e.getEntity().getScoreboardTags().contains(TAG)) e.setCancelled(true);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (round == null) return;
        for (UUID u : round.disguises.keySet()) {
            Player hidden = Bukkit.getPlayer(u);
            if (hidden != null) e.getPlayer().hidePlayer(plugin, hidden);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        joined.remove(e.getPlayer().getUniqueId());
        leave(e.getPlayer().getUniqueId(), "left the game");
    }

    // ---- /sheep

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            Msg.err(sender, "Only players can do this.");
            return true;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "join" -> {
                String why = busy.apply(p);
                if (why != null) Msg.err(p, why);
                else if (!joined.add(p.getUniqueId())) Msg.info(p, "You are in already.");
                else tell("§f" + p.getName() + " §7wants to play hide among the sheep. §f/sheep join");
            }
            case "leave" -> {
                joined.remove(p.getUniqueId());
                leave(p.getUniqueId(), "gave up");
                Msg.info(p, "You are out.");
            }
            case "start" -> {
                if (!p.hasPermission(MANAGE)) Msg.err(p, "You don't have permission.");
                else if (round != null) Msg.err(p, "A round is running. /sheep stop ends it.");
                else {
                    int seekers = 1;
                    if (args.length > 1 && args[1].matches("\\d{1,2}")) seekers = Integer.parseInt(args[1]);
                    begin(p, seekers);
                    if (round != null) audit.record(p.getName(), "sheep.start", p.getWorld().getName(), "");
                }
            }
            case "stop" -> {
                if (!p.hasPermission(MANAGE)) Msg.err(p, "You don't have permission.");
                else if (round == null) Msg.info(p, "No round is running.");
                else {
                    finish("The round was stopped.");
                    audit.record(p.getName(), "sheep.stop", p.getWorld().getName(), "");
                }
            }
            default -> {
                Msg.info(p, "Hide among the sheep: everyone but the seeker looks like a sheep.");
                Msg.info(p, "/sheep join, then an operator stands on flat ground and does /sheep start.");
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return List.of();
        return Lookup.matching(sender.hasPermission(MANAGE) ? List.of("join", "leave", "start", "stop") : List.of("join", "leave"), args);
    }
}
