package com.mcserver.discordbot.game.hub;

import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * What players have only in the ready-made hub: a compass that opens the list of game modes, a feather that starts the parkour, a double jump and speed.
 * All of it is taken back the moment they leave, and once more a little later in case something was missed. The double
 * jump borrows Minecraft's own flying, so a mark on the player says that it is lent. Main thread.
 */
public final class HubPerks implements Listener {

    private static final NamespacedKey JUMP = new NamespacedKey("cubora", "lobby_jump");
    private static final NamespacedKey COMPASS = new NamespacedKey("cubora", "lobby_compass");
    private static final NamespacedKey FEATHER = new NamespacedKey("cubora", "lobby_parkour");
    /** The middle of the hotbar; with the feather both stand around it. */
    private static final int MIDDLE = 4;
    private static final int LEFT = 3;
    private static final int RIGHT = 5;
    /** Ticks. Short, so that nothing is left over when the server crashes. */
    private static final int SPEED_LASTS = 60;

    private final SettingsService settings;
    private final Predicate<Player> here;
    private final Predicate<Player> jumping;
    private final Predicate<Player> ownItems;
    private final Consumer<Player> menu;
    private final Predicate<Player> parkour;
    private final Consumer<Player> jump;
    private int ticks;

    /**
     * @param here     in the hub and not in a match
     * @param jumping  on the parkour, where nothing may help
     * @param ownItems the player has the items that belong here, so one may be added
     * @param parkour  the parkour can be played
     */
    HubPerks(SettingsService settings, Predicate<Player> here, Predicate<Player> jumping, Predicate<Player> ownItems, Consumer<Player> menu, Predicate<Player> parkour, Consumer<Player> jump) {
        this.settings = settings;
        this.here = here;
        this.jumping = jumping;
        this.ownItems = ownItems;
        this.menu = menu;
        this.parkour = parkour;
        this.jump = jump;
    }

    /** True when the player can only fly because the hub lent it to them. */
    public static boolean lent(Player p) {
        return p.getPersistentDataContainer().has(JUMP, PersistentDataType.BYTE);
    }

    /** Every five ticks. */
    void tick() {
        boolean all = ++ticks % 4 == 0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            boolean in = here.test(p);
            if (!in && !all) continue;
            boolean free = in && !jumping.test(p);
            if (free && settings.getBoolean("hub.double-jump")) lend(p);
            else ground(p);
            int speed = (int) settings.getInt("hub.speed");
            if (!free || speed == 0) slow(p);
            else if (left(p) < SPEED_LASTS / 2) p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, SPEED_LASTS, speed - 1, false, false, false));
            if (!in || !settings.getBoolean("hub.compass")) take(p);
            else if (ownItems.test(p)) give(p);
        }
    }

    /** Takes everything back at once. */
    void off(Player p) {
        ground(p);
        slow(p);
        take(p);
    }

    void stop() {
        for (Player p : Bukkit.getOnlinePlayers()) off(p);
    }

    /** Before the parkour: the player keeps the compass. */
    void still(Player p) {
        ground(p);
        slow(p);
    }

    // ---- double jump

    private static boolean walks(Player p) {
        return p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE;
    }

    private static void lend(Player p) {
        if (!walks(p)) {
            p.getPersistentDataContainer().remove(JUMP); // flying is their own now
            return;
        }
        if (!lent(p)) {
            if (p.getAllowFlight()) return; // someone let them fly
            p.getPersistentDataContainer().set(JUMP, PersistentDataType.BYTE, (byte) 1);
        }
        if (!p.getAllowFlight() && ((Entity) p).isOnGround()) p.setAllowFlight(true);
    }

    private static void ground(Player p) {
        if (!lent(p)) return;
        p.getPersistentDataContainer().remove(JUMP);
        if (!walks(p)) return;
        p.setFlying(false);
        p.setAllowFlight(false);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onFly(PlayerToggleFlightEvent e) {
        Player p = e.getPlayer();
        if (!e.isFlying() || !lent(p) || !walks(p)) return;
        e.setCancelled(true);
        p.setAllowFlight(false); // until they stand again
        if (!here.test(p) || jumping.test(p)) return;
        Vector way = p.getLocation().getDirection().setY(0);
        if (way.lengthSquared() > 0.001) way.normalize().multiply(1.1);
        p.setVelocity(way.setY(0.85));
        p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation(), 12, 0.3, 0.1, 0.3, 0.02);
        p.getWorld().playSound(p.getLocation(), "minecraft:entity.bat.takeoff", 0.5f, 1.3f);
    }

    /** Thrown by a launch pad: far through the air, where the player looks. */
    static void launch(Player p) {
        Vector way = p.getLocation().getDirection().setY(0);
        if (way.lengthSquared() > 0.001) way.normalize().multiply(2.6);
        p.setFallDistance(0);
        p.setVelocity(way.setY(1.2));
        p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation(), 25, 0.3, 0.1, 0.3, 0.1);
        p.getWorld().playSound(p.getLocation(), "minecraft:entity.firework_rocket.large_blast", 0.8f, 1f);
    }

    // ---- speed

    /** Ticks our speed still lasts, 0 without it. */
    private static int left(Player p) {
        PotionEffect now = p.getPotionEffect(PotionEffectType.SPEED);
        return now == null ? 0 : now.getDuration();
    }

    private static void slow(Player p) {
        PotionEffect now = p.getPotionEffect(PotionEffectType.SPEED);
        if (now != null && !now.hasParticles() && !now.hasIcon() && !now.isInfinite() && now.getDuration() <= SPEED_LASTS) p.removePotionEffect(PotionEffectType.SPEED);
    }

    // ---- compass

    private static boolean is(ItemStack item) {
        return is(item, COMPASS) || is(item, FEATHER);
    }

    private static boolean is(ItemStack item, NamespacedKey mark) {
        return item != null && item.hasItemMeta() && item.getItemMeta().getPersistentDataContainer().has(mark, PersistentDataType.BYTE);
    }

    private void give(Player p) {
        if (is(p.getItemOnCursor())) return;
        PlayerInventory inv = p.getInventory();
        boolean both = parkour.test(p);
        boolean fresh = !has(inv, COMPASS);
        if (!both) for (int i = 0; i < inv.getSize(); i++) if (is(inv.getItem(i), FEATHER)) inv.setItem(i, null);
        put(p, COMPASS, both ? LEFT : MIDDLE, Material.COMPASS, "§b§l", "Game modes", "Right-click to choose where to go");
        if (both) put(p, FEATHER, RIGHT, Material.FEATHER, "§a§l", "Endless parkour", "Right-click to start jumping");
        if (fresh && is(inv.getItem(both ? LEFT : MIDDLE), COMPASS)) inv.setHeldItemSlot(both ? LEFT : MIDDLE);
    }

    private static boolean has(PlayerInventory inv, NamespacedKey mark) {
        for (ItemStack i : inv.getContents()) if (is(i, mark)) return true;
        return false;
    }

    private static void put(Player p, NamespacedKey mark, int wanted, Material what, String colour, String name, String about) {
        PlayerInventory inv = p.getInventory();
        if (is(inv.getItem(wanted), mark)) return;
        // It moves when the place in the middle is free again, and never pushes away what somebody has there.
        boolean free = inv.getItem(wanted) == null;
        if (!free && has(inv, mark)) return;
        int slot = free ? wanted : inv.firstEmpty();
        if (slot < 0) return; // a full inventory; /hub menu does the same
        for (int i = 0; i < inv.getSize(); i++) if (is(inv.getItem(i), mark)) inv.setItem(i, null);
        ItemStack item = Items.make(what, 1, colour + Msg.tr(p, name), List.of("§7" + Msg.tr(p, about)));
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(mark, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        inv.setItem(slot, item);
    }

    private static void take(Player p) {
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) if (is(inv.getItem(i))) inv.setItem(i, null);
        if (is(p.getItemOnCursor())) p.setItemOnCursor(null);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUse(PlayerInteractEvent e) {
        if (e.getAction() == Action.PHYSICAL || !is(e.getItem())) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND || !here.test(e.getPlayer())) return;
        if (is(e.getItem(), COMPASS)) menu.accept(e.getPlayer());
        else if (!jumping.test(e.getPlayer())) jump.accept(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent e) {
        if (is(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (is(e.getMainHandItem()) || is(e.getOffHandItem())) e.setCancelled(true);
    }

    /** It stays where it is, so it can end up in no chest. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) {
        boolean key = e.getClick() == ClickType.NUMBER_KEY && is(e.getWhoClicked().getInventory().getItem(e.getHotbarButton()));
        if (key || is(e.getCurrentItem()) || is(e.getCursor())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent e) {
        if (is(e.getOldCursor())) e.setCancelled(true);
    }

    // ---- leaving

    /** Before anyone puts the player's items away. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onWorld(PlayerChangedWorldEvent e) {
        if (!here.test(e.getPlayer())) off(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        off(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent e) {
        off(e.getPlayer());
    }
}
