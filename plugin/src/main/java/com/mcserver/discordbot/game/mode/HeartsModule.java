package com.mcserver.discordbot.game.mode;

import com.mcserver.discordbot.OldName;
import com.mcserver.discordbot.compat.ServerCompat;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.util.Confirm;
import com.mcserver.discordbot.game.util.Inventories;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.game.util.Toggles;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The {@code hearts} module (Lifesteal). A kill moves hearts from the victim to the killer; at zero hearts a player is
 * eliminated until someone revives them. Farming is limited: the same pair counts again only after a wait, and by
 * default not between players on one internet address (compared while both are online, never stored). Leaving during
 * a fight counts as a death. Extra or missing hearts are a temporary change to maximum health that is never written
 * into the player file, so switching the module off gives everyone their normal ten hearts back.
 */
public final class HeartsModule extends LifeModule {

    public static final String ADMIN = "cubora.hearts.admin";
    private static final NamespacedKey MODIFIER = new NamespacedKey("cubora", "cubora-hearts");
    private static final UUID MODIFIER_ID = UUID.fromString("5b0f3d0e-7f0a-4d52-9a35-6d1c0b9f4e11");

    private record Fight(UUID with, String name, long until) { }

    private final NamespacedKey key;
    private final Map<UUID, Fight> fights = new HashMap<>(); // main thread
    private Predicate<Player> exempt = p -> false;
    private final Set<UUID> busy = new HashSet<>(); // main thread
    private final Confirm confirm = new Confirm();

    public HeartsModule(Plugin plugin, Database db, SettingsService settings, LifeStore store, EliminationGuard guard, PlayerDirectory directory, AuditLog audit) {
        super("hearts", LifeStore.Mode.HEARTS, plugin, db, settings, store, guard, directory, audit);
        this.key = new NamespacedKey(plugin, "heart");
    }

    @Override
    LifeStore.Rules rules() {
        return new LifeStore.Rules(number("start"), number("max"), floor(), 0);
    }

    @Override
    String text(int amount) {
        return amount + (amount == 1 ? " heart" : " hearts");
    }

    @Override
    public void stop() {
        super.stop();
        fights.clear();
        busy.clear();
        confirm.clear();
    }

    @Override
    void show(Player player, LifeStore.Entry entry) {
        AttributeInstance health = player.getAttribute(ServerCompat.maxHealth());
        if (health == null) return;
        ServerCompat.removeModifier(health, MODIFIER);
        double extra = Math.max(1, entry.amount()) * 2.0 - health.getBaseValue();
        if (extra != 0) health.addTransientModifier(ServerCompat.addition(MODIFIER, MODIFIER_ID, extra));
        if (player.getHealth() > health.getValue()) player.setHealth(health.getValue());
    }

    @Override
    void hide(Player player) {
        AttributeInstance health = player.getAttribute(ServerCompat.maxHealth());
        if (health == null) return;
        ServerCompat.removeModifier(health, MODIFIER);
        if (!player.isDead() && player.getHealth() > health.getValue()) player.setHealth(health.getValue());
    }

    // ---- fighting

    private Fight fight(Player player) {
        Fight f = fights.get(player.getUniqueId());
        return f == null || f.until() < System.currentTimeMillis() ? null : f;
    }

    /** Hits between these players are a game: they start no fight. */
    public void exempt(Predicate<Player> rule) {
        exempt = rule;
    }

    public boolean fighting(Player player) {
        return fight(player) != null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        Player attacker = attacker(event.getDamager());
        int seconds = number("combat-seconds");
        if (attacker == null || attacker == victim || seconds <= 0 || exempt.test(victim) || exempt.test(attacker)) return;
        long until = System.currentTimeMillis() + seconds * 1000L;
        if (fight(victim) == null) Msg.info(victim, "You are in a fight for " + seconds + " seconds. Don't leave.");
        if (fight(attacker) == null) Msg.info(attacker, "You are in a fight for " + seconds + " seconds. Don't leave.");
        fights.put(victim.getUniqueId(), new Fight(attacker.getUniqueId(), attacker.getName(), until));
        fights.put(attacker.getUniqueId(), new Fight(victim.getUniqueId(), victim.getName(), until));
    }

    private static Player attacker(Entity damager) {
        if (damager instanceof Player p) return p;
        return damager instanceof Projectile shot && shot.getShooter() instanceof Player p ? p : null;
    }

    /** No escaping a fight with /home or /spawn. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (event.getCause() != PlayerTeleportEvent.TeleportCause.PLUGIN && event.getCause() != PlayerTeleportEvent.TeleportCause.COMMAND) return;
        Player player = event.getPlayer();
        if (player.isDead() || guard.isOut(player) || player.hasPermission(ADMIN) || fight(player) == null) return;
        event.setCancelled(true);
        Msg.err(player, "You can't teleport during a fight.");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Fight f = fight(victim);
        fights.remove(victim.getUniqueId());
        Player killer = victim.getKiller();
        if (killer == null && f != null) killer = Bukkit.getPlayer(f.with());
        if (killer != null && killer != victim) killed(killer, victim);
        else if (on("natural-loss")) natural(victim);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        Fight f = fight(player);
        fights.remove(player.getUniqueId());
        // Only leaving by choice counts: kicks, time-outs and errors are not the player's doing.
        if (f == null || player.isDead() || !on("combat-log") || event.getReason() != PlayerQuitEvent.QuitReason.DISCONNECTED) return;
        Player other = Bukkit.getPlayer(f.with());
        if (other != null && !other.isDead()) killed(other, player);
    }

    private void killed(Player killer, Player victim) {
        if (guard.isOut(killer) || guard.isOut(victim)) return;
        if (!on("same-address") && sameAddress(killer, victim)) {
            Msg.info(killer, "No hearts: you and " + victim.getName() + " play from the same connection.");
            return;
        }
        UUID killerId = killer.getUniqueId();
        UUID victimId = victim.getUniqueId();
        String killerName = killer.getName();
        String victimName = victim.getName();
        LifeStore.Rules rules = rules();
        String season = season();
        int steal = number("steal");
        long repeat = number("repeat-minutes") * 60L;
        Tasks.db(plugin, db, () -> store.kill(season, killerId, killerName, victimId, victimName, steal, repeat, rules, now()), r -> {
            if (r == null) return;
            Player k = Bukkit.getPlayer(killerId);
            Player v = Bukkit.getPlayer(victimId);
            if (r.status() == LifeStore.KillStatus.REPEATED) {
                if (k != null) Msg.info(k, "No hearts: you killed " + victimName + " only a moment ago.");
                return;
            }
            if (k != null) {
                apply(k, r.killer());
                Msg.ok(k, r.gained() > 0 ? "You took " + text(r.gained()) + " from " + victimName + ". You have " + text(r.killer().amount()) + "."
                        : r.lost() > 0 ? victimName + " lost " + text(r.lost()) + ", but you are already full." : victimName + " has nothing left to lose.");
            }
            if (v != null) {
                if (r.lost() > 0) Msg.err(v, killerName + " took " + text(r.lost()) + ". You have " + text(r.victim().amount()) + " left.");
                apply(v, r.victim());
            }
            if (r.victim().out()) announce("§c" + victimName + " lost their last heart to " + killerName + ".");
        });
    }

    private static boolean sameAddress(Player a, Player b) {
        return a.getAddress() != null && b.getAddress() != null && a.getAddress().getAddress() != null
                && a.getAddress().getAddress().equals(b.getAddress().getAddress());
    }

    private void natural(Player victim) {
        if (guard.isOut(victim)) return;
        UUID uuid = victim.getUniqueId();
        String name = victim.getName();
        LifeStore.Rules rules = rules();
        String season = season();
        Tasks.db(plugin, db, () -> store.lose(LifeStore.Mode.HEARTS, season, uuid, name, 1, "", "DEATH", rules, now()), e -> {
            if (e == null) return;
            Player v = Bukkit.getPlayer(uuid);
            if (v != null) {
                Msg.err(v, "You lost a heart. You have " + text(e.amount()) + " left.");
                apply(v, e);
            }
            if (e.out()) announce("§c" + name + " lost their last heart.");
        });
    }

    // ---- heart items

    private ItemStack heart(String id, String maker) {
        ItemStack item = Items.make(Material.NETHER_STAR, "§cHeart", "§7Right-click to gain a heart.", "§7From " + maker, "§8" + id.substring(0, 8));
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
        item.setItemMeta(meta);
        return item;
    }

    private String heartId(ItemStack item) {
        if (item == null || item.getType() != Material.NETHER_STAR || !item.hasItemMeta()) return null;
        return OldName.get(item.getItemMeta().getPersistentDataContainer(), key, PersistentDataType.STRING);
    }

    private void withdraw(Player player) {
        if (!Toggles.on(settings, player, "hearts.withdraw", "Withdrawing hearts")) return;
        if (!player.hasPermission("cubora.hearts.withdraw")) {
            Msg.err(player, "You don't have permission.");
            return;
        }
        if (fight(player) != null || guard.isOut(player) || player.isDead()) {
            Msg.err(player, "You can't do that right now.");
            return;
        }
        if (!Inventories.canFit(player, List.of(new ItemStack(Material.NETHER_STAR)))) {
            Msg.err(player, "Make room in your inventory first.");
            return;
        }
        UUID uuid = player.getUniqueId();
        if (!busy.add(uuid)) return;
        String name = player.getName();
        String itemId = UUID.randomUUID().toString();
        LifeStore.Rules rules = rules();
        String season = season();
        Tasks.db(plugin, db, () -> store.withdraw(season, uuid, name, itemId, rules, now()), r -> {
            busy.remove(uuid);
            if (r == null) {
                Msg.err(player, "Could not do that (database error). You kept your heart.");
            } else if (!r.ok()) {
                Msg.err(player, "You need to keep at least one heart.");
            } else if (!player.isOnline()) {
                db.async(() -> store.use(season, itemId, uuid, name, rules, now())); // they left first: put it straight back
            } else {
                Inventories.giveOrDrop(player, List.of(heart(itemId, name)));
                apply(player, r.actor());
                Msg.ok(player, "You took out a heart. You have " + text(r.actor().amount()) + " left.");
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)) return;
        String itemId = heartId(event.getItem());
        if (itemId == null) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        if (!busy.add(uuid)) return;
        String name = player.getName();
        LifeStore.Rules rules = rules();
        String season = season();
        Tasks.db(plugin, db, () -> store.use(season, itemId, uuid, name, rules, now()), r -> {
            busy.remove(uuid);
            if (r == null) {
                Msg.err(player, "Could not use the heart (database error). Keep it and try again.");
                return;
            }
            switch (r.status()) {
                case OK -> {
                    remove(player, itemId);
                    Player online = Bukkit.getPlayer(uuid);
                    if (online != null) apply(online, r.actor());
                    Msg.ok(player, "You gained a heart. You have " + text(r.actor().amount()) + ".");
                }
                case FULL -> Msg.err(player, "You already have the most hearts possible (" + rules.max() + ").");
                case OTHER_SEASON -> Msg.err(player, "This heart belongs to another season.");
                default -> {
                    remove(player, itemId);
                    Msg.err(player, "That heart was already used, so it was removed.");
                }
            }
        });
    }

    private void remove(Player player, String itemId) {
        ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            if (!itemId.equals(heartId(contents[i]))) continue;
            if (contents[i].getAmount() > 1) contents[i].setAmount(contents[i].getAmount() - 1);
            else player.getInventory().setItem(i, null);
            return;
        }
    }

    // ---- commands

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "" -> {
                if (sender instanceof Player p) showOne(sender, p.getName());
                else usage(sender);
            }
            case "top" -> list(sender, false);
            case "eliminated" -> list(sender, true);
            case "withdraw" -> {
                if (sender instanceof Player p) withdraw(p);
                else Msg.err(sender, "Only players have hearts.");
            }
            case "revive" -> {
                if (args.length == 2) revive(sender, args[1]);
                else usage(sender);
            }
            case "set", "season" -> {
                if (!sender.hasPermission(ADMIN)) Msg.err(sender, "You don't have permission.");
                else if (sub.equals("set")) set(sender, args);
                else season(sender, Lookup.rest(args, 1), confirm);
            }
            case "help" -> usage(sender);
            default -> showOne(sender, args[0]);
        }
        return true;
    }

    private void revive(CommandSender sender, String targetName) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "From the console use /hearts set <player> <amount>.");
            return;
        }
        if (!Toggles.on(settings, sender, "hearts.revive", "Reviving players")) return;
        if (!sender.hasPermission("cubora.hearts.revive")) {
            Msg.err(sender, "You don't have permission.");
            return;
        }
        if (guard.isOut(player)) {
            Msg.err(sender, "You are out yourself.");
            return;
        }
        int cost = number("revive-cost");
        int gain = number("revive-hearts");
        LifeStore.Rules rules = rules();
        String season = season();
        UUID uuid = player.getUniqueId();
        Lookup.player(plugin, db, directory, sender, targetName, who -> {
            if (!confirm.check(uuid, "revive " + who.uuid())) {
                Msg.info(sender, "Reviving " + who.name() + " costs you " + text(cost) + ". Type it again within 30 seconds to confirm.");
                return;
            }
            Tasks.db(plugin, db, () -> store.transfer(LifeStore.Mode.HEARTS, season, uuid, player.getName(), who.uuid(), cost, gain, true, "REVIVE", rules, now()), r -> {
                if (r == null) Msg.err(sender, "Could not do that (database error). Nothing changed.");
                else if (r.status() == LifeStore.Status.NOT_ENOUGH) Msg.err(sender, "You need more than " + text(cost) + " for that.");
                else if (!r.ok()) Msg.err(sender, who.name() + " is not out.");
                else {
                    if (player.isOnline()) apply(player, r.actor());
                    Player back = Bukkit.getPlayer(who.uuid());
                    if (back != null) apply(back, r.target());
                    Msg.ok(sender, "You revived " + who.name() + ". You have " + text(r.actor().amount()) + " left.");
                    announce("§a" + player.getName() + " revived " + who.name() + ".");
                }
            });
        });
    }

    private static void usage(CommandSender sender) {
        Msg.info(sender, "/hearts [player] | top | eliminated | withdraw | revive <player>"
                + (sender.hasPermission(ADMIN) ? " | set <player> <amount> | season <name>" : ""));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            out.addAll(List.of("top", "eliminated", "withdraw", "revive"));
            if (sender.hasPermission(ADMIN)) out.addAll(List.of("set", "season"));
            out.addAll(Lookup.onlineNames());
        } else if (args.length == 2 && (args[0].equalsIgnoreCase("set") || args[0].equalsIgnoreCase("revive"))) out.addAll(Lookup.onlineNames());
        return matching(out, args);
    }
}
