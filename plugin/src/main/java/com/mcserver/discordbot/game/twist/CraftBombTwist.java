package com.mcserver.discordbot.game.twist;

import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Everything somebody crafts blows up ten seconds later, wherever it is then. */
final class CraftBombTwist extends Twist {

    static final Info INFO = Info.of("craft-bomb", "Crafted things explode", "Everything you craft explodes after 10 seconds.", "TNT", CraftBombTwist::new)
            .how("Use it fast, throw it away or place it somewhere: it blows up where it is after 10 seconds.", "What you craft into something else in time does not explode, but the new thing does.");

    private static final int SECONDS = 10;
    private static final float IN_HAND = 1.2f; // hurts a lot, but someone healthy lives
    private static final float ELSEWHERE = 2.5f;

    /** @param by who made it */
    private record Bomb(Player by, int at) { }

    private final NamespacedKey key = new NamespacedKey("cubora", "craft_bomb");
    private final Map<Integer, Bomb> bombs = new HashMap<>();
    private final Map<Integer, Location> placed = new HashMap<>();
    /** The mark for what each player crafts next. */
    private final Map<UUID, Integer> batches = new HashMap<>();
    private int next;
    private int clock;

    private Integer id(ItemStack item) {
        return item == null || !item.hasItemMeta() ? null : item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.INTEGER);
    }

    /** The mark is on what the grid shows already, so that it is also on everything that one shift click makes. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepare(PrepareItemCraftEvent e) {
        ItemStack made = e.getInventory().getResult();
        if (!(e.getView().getPlayer() instanceof Player p) || made == null || made.getType().isAir() || !stage.plays(p)) return;
        ItemStack marked = made.clone();
        ItemMeta meta = marked.getItemMeta();
        if (meta == null) return;
        meta.getPersistentDataContainer().set(key, PersistentDataType.INTEGER, batches.computeIfAbsent(p.getUniqueId(), u -> ++next));
        marked.setItemMeta(meta);
        e.getInventory().setResult(marked);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraft(CraftItemEvent e) {
        Integer id = id(e.getCurrentItem());
        if (id == null || !(e.getWhoClicked() instanceof Player p)) return;
        bombs.putIfAbsent(id, new Bomb(p, clock + SECONDS));
        stage.later(1, () -> batches.remove(p.getUniqueId()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        Integer id = id(e.getItemInHand());
        if (id != null && bombs.containsKey(id)) placed.put(id, e.getBlock().getLocation().add(0.5, 0.5, 0.5));
    }

    @Override
    protected void second() {
        clock++;
        for (Map.Entry<Integer, Bomb> one : Map.copyOf(bombs).entrySet()) {
            int left = one.getValue().at() - clock;
            if (left > 0) {
                Player by = one.getValue().by();
                if (left <= 5 && by.isOnline() && stage.plays(by)) stage.hint(by, "§cWhat you crafted explodes in " + left);
                continue;
            }
            bombs.remove(one.getKey());
            blow(one.getKey());
        }
    }

    /** What lies in a chest keeps quiet: chests of others must not be searched, or blown up. */
    private void blow(int id) {
        Location stands = placed.remove(id);
        if (stands != null && !stands.getBlock().getType().isAir()) {
            explode(stands, ELSEWHERE);
            return;
        }
        for (Player p : stage.players()) {
            boolean had = false;
            ItemStack[] all = p.getInventory().getContents();
            for (int i = 0; i < all.length; i++) {
                if (!Integer.valueOf(id).equals(id(all[i]))) continue;
                p.getInventory().setItem(i, null);
                had = true;
            }
            if (Integer.valueOf(id).equals(id(p.getItemOnCursor()))) {
                p.setItemOnCursor(null);
                had = true;
            }
            if (had) {
                explode(p.getLocation().add(0, 1, 0), IN_HAND);
                return;
            }
        }
        for (Player p : stage.players()) {
            for (Item lying : p.getWorld().getNearbyEntitiesByType(Item.class, p.getLocation(), 64)) {
                if (!Integer.valueOf(id).equals(id(lying.getItemStack()))) continue;
                Location at = lying.getLocation();
                lying.remove();
                explode(at, ELSEWHERE);
                return;
            }
        }
    }

    private static void explode(Location at, float power) {
        at.getWorld().createExplosion(at, power, false, true);
    }

    /** Without the mark, things stack with others of their kind again. */
    @Override
    protected void leave(Player p) {
        ItemStack[] all = p.getInventory().getContents();
        for (int i = 0; i < all.length; i++) {
            if (id(all[i]) == null) continue;
            ItemMeta meta = all[i].getItemMeta();
            meta.getPersistentDataContainer().remove(key);
            all[i].setItemMeta(meta);
            p.getInventory().setItem(i, all[i]);
        }
    }
}
