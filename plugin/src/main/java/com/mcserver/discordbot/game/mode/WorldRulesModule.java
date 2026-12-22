package com.mcserver.discordbot.game.mode;

import com.mcserver.discordbot.compat.ServerCompat;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The {@code worldrules} module: simple rules for chosen worlds. It never changes a world's game rules, so switching
 * it off leaves every world as it was. {@code /worldrules} shows which rules hold where.
 */
public final class WorldRulesModule implements Listener, CommandExecutor, TabCompleter {

    /** Modules whose commands and payouts stop in a money-off world. */
    public static final Set<String> MONEY = Set.of("economy", "trade", "shop", "auction", "bank", "banknotes", "bounties", "crates", "rewards", "jobs", "chestshops");

    private static final Map<String, String> RULES = new LinkedHashMap<>();

    static {
        RULES.put("pvp-off-worlds", "no PvP");
        RULES.put("keep-inventory-worlds", "items and XP kept on death");
        RULES.put("no-hunger-worlds", "no hunger");
        RULES.put("no-fall-damage-worlds", "no fall damage");
        RULES.put("no-explosion-worlds", "explosions break nothing");
        RULES.put("no-monster-worlds", "no natural monsters");
        RULES.put("money-off-worlds", "no money, trading or shops");
    }

    private final SettingsService settings;

    public WorldRulesModule(SettingsService settings) {
        this.settings = settings;
    }

    private boolean on(String rule, World world) {
        return WorldList.contains(settings.get("worldrules." + rule), world.getName());
    }

    /** Is money switched off here for this module? Only call it for a running module. */
    public boolean moneyOff(String world, String moduleId) {
        return MONEY.contains(moduleId) && WorldList.contains(settings.get("worldrules.money-off-worlds"), world);
    }

    private static Player source(Entity by) {
        if (by instanceof Player p) return p;
        if (by instanceof Projectile shot && shot.getShooter() instanceof Player p) return p;
        if (by instanceof TNTPrimed tnt && tnt.getSource() instanceof Player p) return p;
        return by instanceof AreaEffectCloud cloud && cloud.getSource() instanceof Player p ? p : null;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim) || !on("pvp-off-worlds", victim.getWorld())) return;
        Player by = source(e.getDamager());
        if (by != null && by != victim) e.setCancelled(true);
    }

    private static boolean harmful(Collection<PotionEffect> effects) {
        return effects.stream().anyMatch(x -> x.getType().getEffectCategory() == PotionEffectType.Category.HARMFUL);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSplash(PotionSplashEvent e) {
        if (!(e.getPotion().getShooter() instanceof Player by) || !on("pvp-off-worlds", by.getWorld()) || !harmful(e.getPotion().getEffects())) return;
        for (var hit : e.getAffectedEntities()) if (hit instanceof Player && hit != by) e.setIntensity(hit, 0);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCloud(AreaEffectCloudApplyEvent e) {
        AreaEffectCloud cloud = e.getEntity();
        if (!(cloud.getSource() instanceof Player by) || !on("pvp-off-worlds", cloud.getWorld())) return;
        boolean bad = harmful(cloud.getCustomEffects())
                || ServerCompat.baseEffects(cloud).stream().anyMatch(x -> x.getEffectCategory() == PotionEffectType.Category.HARMFUL);
        if (bad) e.getAffectedEntities().removeIf(hit -> hit instanceof Player && hit != by);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent e) {
        if (!on("keep-inventory-worlds", e.getEntity().getWorld()) || e.getKeepInventory()) return;
        e.setKeepInventory(true);
        e.setKeepLevel(true);
        e.getDrops().clear();
        e.setDroppedExp(0);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHunger(FoodLevelChangeEvent e) {
        if (e.getFoodLevel() < e.getEntity().getFoodLevel() && on("no-hunger-worlds", e.getEntity().getWorld())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFall(EntityDamageEvent e) {
        if (e.getCause() == EntityDamageEvent.DamageCause.FALL && e.getEntity() instanceof Player && on("no-fall-damage-worlds", e.getEntity().getWorld())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        if (on("no-explosion-worlds", e.getLocation().getWorld())) e.blockList().clear();
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        if (on("no-explosion-worlds", e.getBlock().getWorld())) e.blockList().clear();
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        boolean natural = switch (e.getSpawnReason()) {
            case NATURAL, REINFORCEMENTS, PATROL, RAID, VILLAGE_INVASION, JOCKEY, MOUNT, TRAP -> true;
            default -> false;
        };
        if (natural && e.getEntity() instanceof Enemy && on("no-monster-worlds", e.getLocation().getWorld())) e.setCancelled(true);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        for (World w : Bukkit.getWorlds()) {
            List<String> active = RULES.entrySet().stream().filter(r -> on(r.getKey(), w)).map(Map.Entry::getValue).toList();
            Msg.raw(sender, "§a" + w.getName() + "§7: " + (active.isEmpty() ? "no special rules" : String.join(", ", active)));
        }
        if (sender.hasPermission("minecord.settings")) Msg.info(sender, "Change them in /settings, module World rules. Separate worlds with commas; * means all.");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return List.of();
    }
}
