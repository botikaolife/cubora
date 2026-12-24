package com.mcserver.discordbot.game.chestshop;

import com.mcserver.discordbot.OldName;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.economy.EconomyService;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.progress.RewardSpec;
import com.mcserver.discordbot.game.shop.ShopCatalog;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Inventories;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.Sign;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.type.Chest;
import org.bukkit.block.data.type.WallSign;
import org.bukkit.block.sign.Side;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * The {@code chestshops} module: a chest with a sign that sells to and buys from other players. {@code /chestshop}.
 * Main thread only. While a trade runs its items are out of the world and in the database; see {@link ShopStore}.
 */
public final class ChestShopsModule implements CommandExecutor, TabCompleter {

    public static final String USE = "cubora.chestshops";
    public static final String CREATE = "cubora.chestshops.create";
    public static final String ADMIN = "cubora.chestshops.admin";
    private static final String UNLIMITED = "cubora.chestshops.unlimited";
    private static final int[] LOTS = {1, 4, 16};
    private static final int FOUND = 10;

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final SettingsService settings;
    private final EconomyService economy;
    private final ShopStore store;
    private final AuditLog audit;
    private final Function<Player, String> busyElsewhere;
    private final NamespacedKey key;
    private final ShopBook book = new ShopBook();
    /** Decoded items by shop. */
    private final Map<Long, ItemStack> goods = new HashMap<>();
    private final Set<UUID> busy = new HashSet<>();
    private BukkitTask daily;
    /** Shops that are not stored yet have a number below zero. */
    private long lastDraft;

    /** @param busyElsewhere why this player can't trade right now (a match, the creative world, a world without money ...), or null */
    public ChestShopsModule(Plugin plugin, Database db, GameConfig config, SettingsService settings, EconomyService economy, ShopStore store, AuditLog audit, Function<Player, String> busyElsewhere) {
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.settings = settings;
        this.economy = economy;
        this.store = store;
        this.audit = audit;
        this.busyElsewhere = busyElsewhere;
        this.key = new NamespacedKey(plugin, "chestshop");
    }

    public ShopListener listener() {
        return new ShopListener(this);
    }

    public void start() {
        book.clear();
        goods.clear();
        for (ShopBook.Shop s : store.load()) add(s);
        daily = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long before = now() - settings.getInt("chestshops.log-days") * 86_400;
            db.async(() -> store.prune(before));
        }, 1200, 20L * 86_400);
    }

    public void stop() {
        if (daily != null) daily.cancel();
        daily = null;
        book.clear();
        goods.clear();
        busy.clear();
    }

    private void add(ShopBook.Shop s) {
        try {
            goods.put(s.id(), Inventories.decode(s.item()).get(0));
        } catch (RuntimeException e) {
            // Kept closed but protected: the chest still has the owner's things in it.
            plugin.getLogger().warning("The item of chest shop " + s.id() + " could not be read, so it is closed: " + e.getMessage());
        }
        book.put(s);
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    private String fmt(long cents) {
        return Money.format(cents, config.currencySymbol());
    }

    // ---- blocks

    static ShopBook.Spot spot(Block b) {
        return new ShopBook.Spot(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
    }

    private static Block block(ShopBook.Spot s) {
        World w = Bukkit.getWorld(s.world());
        return w == null ? null : w.getBlockAt(s.x(), s.y(), s.z());
    }

    static boolean isChest(Material m) {
        return m == Material.CHEST || m == Material.TRAPPED_CHEST || m == Material.BARREL || m.name().endsWith("COPPER_CHEST");
    }

    /** The other half of a double chest, or null. */
    static Block otherHalf(Block b) {
        if (!(b.getBlockData() instanceof Chest c) || c.getType() == Chest.Type.SINGLE) return null;
        BlockFace[] round = {BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST};
        for (int i = 0; i < 4; i++) if (round[i] == c.getFacing()) return b.getRelative(round[(i + (c.getType() == Chest.Type.LEFT ? 1 : 3)) % 4]);
        return null;
    }

    boolean none() {
        return book.isEmpty();
    }

    /** The shop this block belongs to: its sign, its chest or the other half of that. */
    ShopBook.Shop at(Block b) {
        ShopBook.Shop s = book.at(spot(b));
        if (s != null || !isChest(b.getType())) return s;
        Block half = otherHalf(b);
        return half == null ? null : book.at(spot(half));
    }

    boolean isSign(ShopBook.Shop s, Block b) {
        return s.sign().equals(spot(b));
    }

    boolean mayManage(Player p, ShopBook.Shop s) {
        return s.owner().equals(p.getUniqueId()) || p.hasPermission(ADMIN);
    }

    /** The chest's own inventory, both halves of it, or null when the chest is gone. */
    private Inventory chest(ShopBook.Shop s) {
        Block b = block(s.chest());
        return b != null && isChest(b.getType()) && b.getState() instanceof Container c ? c.getInventory() : null;
    }

    /** Old versions write the same enchantment or name in more than one way, which {@code isSimilar} alone takes for different items. */
    private static boolean same(ItemStack item, ItemStack like) {
        if (item == null || item.getType() != like.getType()) return false;
        return item.isSimilar(like) || Objects.equals(item.getItemMeta(), like.getItemMeta());
    }

    private static int count(Inventory in, ItemStack like) {
        int n = 0;
        for (ItemStack i : in.getStorageContents()) if (same(i, like)) n += i.getAmount();
        return n;
    }

    private static int room(Inventory in, ItemStack like) {
        int n = 0;
        for (ItemStack i : in.getStorageContents()) {
            if (i == null || i.getType().isAir()) n += like.getMaxStackSize();
            else if (same(i, like)) n += Math.max(0, i.getMaxStackSize() - i.getAmount());
        }
        return n;
    }

    /** Takes {@code n} out of the ordinary slots; there must be enough. Armour and the off hand are left alone. */
    private static void take(Inventory in, ItemStack like, int n) {
        ItemStack[] all = in.getStorageContents();
        for (int i = 0; i < all.length && n > 0; i++) {
            if (!same(all[i], like)) continue;
            int here = Math.min(n, all[i].getAmount());
            n -= here;
            if (here == all[i].getAmount()) all[i] = null;
            else all[i].setAmount(all[i].getAmount() - here);
        }
        in.setStorageContents(all);
    }

    private static List<ItemStack> stacks(ItemStack like, int n) {
        List<ItemStack> out = new ArrayList<>();
        for (int left = n; left > 0; left -= like.getMaxStackSize()) {
            ItemStack s = like.clone();
            s.setAmount(Math.min(left, like.getMaxStackSize()));
            out.add(s);
        }
        return out;
    }

    /** The sign belongs to a shop that is gone: a leftover from an older copy of the world or of the database. */
    boolean leftover(Block b) {
        return b.getState() instanceof Sign s && OldName.has(s.getPersistentDataContainer(), key, PersistentDataType.LONG) && book.at(spot(b)) == null;
    }

    private void write(ShopBook.Shop s) {
        Block b = block(s.sign());
        if (b == null || !(b.getState() instanceof Sign sign)) return;
        sign.getPersistentDataContainer().set(key, PersistentDataType.LONG, s.id());
        List<String> lines = List.of("§1" + s.ownerName(), "§0" + s.lot() + "x " + s.label(), s.sell() > 0 ? "§2Buy: " + fmt(s.sell()) : "", s.buy() > 0 ? "§4Sell: " + fmt(s.buy()) : "");
        for (int i = 0; i < 4; i++) sign.getSide(Side.FRONT).line(i, LegacyComponentSerializer.legacySection().deserialize(lines.get(i)));
        sign.update(true, false);
    }

    /** Takes the shop away; the chest and what is in it stay. */
    void close(ShopBook.Shop s, String by) {
        if (book.remove(s.id()) == null) return;
        goods.remove(s.id());
        Block sign = block(s.sign());
        if (sign != null && sign.getState() instanceof Sign) sign.setType(Material.AIR);
        db.async(() -> store.delete(s.id()));
        if (by != null) audit.record(by, "chestshop.remove", s.ownerName(), s.label() + " at " + where(s));
    }

    private static String where(ShopBook.Shop s) {
        return s.chest().world() + " " + s.chest().x() + " " + s.chest().y() + " " + s.chest().z();
    }

    // ---- clicks on a shop

    /** Right click on the chest or the sign. True when the click is ours and nothing else should happen. */
    boolean clicked(Player p, Block b, ShopBook.Shop s) {
        boolean sign = isSign(s, b);
        if (chest(s) == null) {
            close(s, null);
            Msg.info(p, "The chest of this shop is gone, so the shop is closed.");
            return true;
        }
        if (s.owner().equals(p.getUniqueId())) {
            if (!sign) return false; // their own chest: it opens
            MenuManager.open(p, managePage(s.id()));
            return true;
        }
        if (!sign && p.isSneaking() && p.hasPermission(ADMIN)) {
            audit.record(p.getName(), "chestshop.open", s.ownerName(), where(s));
            return false;
        }
        String no = refusal(p);
        if (no != null) Msg.err(p, no);
        else MenuManager.open(p, tradePage(s.id()));
        return true;
    }

    private String refusal(Player p) {
        if (!p.hasPermission(USE)) return "You don't have permission to use chest shops.";
        if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) return "Not in this game mode.";
        if (!settings.isModuleEnabled("chestshops")) return "Chest shops are switched off.";
        return busyElsewhere.apply(p);
    }

    private ItemStack icon(ShopBook.Shop s, List<String> more) {
        ItemStack like = goods.get(s.id());
        ItemStack item = like == null ? new ItemStack(Material.BARRIER) : like.clone();
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
        for (ItemStack line : List.of(Items.make(Material.PAPER, 1, " ", more))) if (line.getItemMeta().lore() != null) lore.addAll(line.getItemMeta().lore());
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private MenuManager.Page tradePage(long id) {
        return p -> {
            ShopBook.Shop s = book.byId(id);
            Inventory in = s == null ? null : chest(s);
            ItemStack like = goods.get(id);
            if (in == null || like == null) {
                Msg.err(p, "This shop is closed.");
                return null;
            }
            MenuManager.Menu m = new MenuManager.Menu("Shop of " + s.ownerName(), 3);
            int stock = count(in, like);
            int mine = count(p.getInventory(), like);
            List<String> about = new ArrayList<>();
            if (s.sell() > 0) about.add("§7In stock: " + stock);
            if (s.buy() > 0) about.add("§7Room for: " + room(in, like));
            about.add("§7You have " + mine);
            m.set(4, icon(s, about), null);
            for (int i = 0; i < LOTS.length; i++) {
                int lots = LOTS[i];
                if (s.sell() > 0 && (lots == 1 || (long) lots * s.lot() <= stock)) {
                    m.set(9 + i, Items.make(Material.LIME_DYE, lots, "§aBuy " + lots * s.lot(), List.of("§7For " + fmt(s.sell() * lots))), e -> trade(p, s, true, lots));
                }
                if (s.buy() > 0 && (lots == 1 || (long) lots * s.lot() <= mine)) {
                    m.set(17 - i, Items.make(Material.ORANGE_DYE, lots, "§6Sell " + lots * s.lot(), List.of("§7For " + fmt(s.buy() * lots - tax(s.buy() * lots)))), e -> trade(p, s, false, lots));
                }
            }
            return m;
        };
    }

    private long tax(long cents) {
        return ShopCatalog.tax(cents, settings.getInt("chestshops.tax-percent"));
    }

    private MenuManager.Page managePage(long id) {
        return p -> {
            ShopBook.Shop s = book.byId(id);
            Inventory in = s == null ? null : chest(s);
            ItemStack like = goods.get(id);
            if (in == null) return null;
            MenuManager.Menu m = new MenuManager.Menu("Your shop", 3);
            m.set(4, icon(s, like == null ? List.of("§cThis item can't be read any more") : List.of("§7In stock: " + count(in, like), "§7Room for: " + room(in, like))), null);
            m.set(10, Items.make(Material.LIME_DYE, 1, s.sell() > 0 ? "§aPlayers buy " + s.lot() + " for " + fmt(s.sell()) : "§7Players can't buy here",
                    List.of("§7Change it with", "§f/chestshop set sell <price or off>")), null);
            m.set(12, Items.make(Material.ORANGE_DYE, 1, s.buy() > 0 ? "§6Players sell " + s.lot() + " for " + fmt(s.buy()) : "§7Players can't sell here",
                    List.of("§7Change it with", "§f/chestshop set buy <price or off>")), null);
            m.set(14, Items.make(Material.WRITABLE_BOOK, "§eLast sales", "§7Click to see them in chat"), e -> {
                MenuManager.close(p);
                sales(p);
            });
            m.set(16, Items.make(Material.TNT, "§cClose this shop", "§7Shift-click. The chest and what is in it stay"), e -> {
                if (!e.isShiftClick()) return;
                ShopBook.Shop now = book.byId(id);
                MenuManager.close(p);
                if (now == null || !mayManage(p, now)) return;
                close(now, null);
                Msg.ok(p, "The shop is closed. The chest and what is in it are still yours.");
            });
            return m;
        };
    }

    // ---- trading

    private void trade(Player p, ShopBook.Shop seen, boolean buys, int wanted) {
        ShopBook.Shop s = book.byId(seen.id());
        String no = refusal(p);
        if (no != null || s == null || !p.getWorld().getName().equals(s.chest().world())) {
            MenuManager.close(p);
            Msg.err(p, no != null ? no : "This shop is closed.");
            return;
        }
        if (s.price(buys) != seen.price(buys) || s.price(buys) <= 0) {
            Msg.err(p, "The price just changed. Look again.");
            MenuManager.refresh(p);
            return;
        }
        Inventory chest = chest(s);
        ItemStack like = goods.get(s.id());
        if (chest == null || like == null) {
            MenuManager.close(p);
            return;
        }
        int lots = ShopBook.lots(count(buys ? chest : p.getInventory(), like), s.lot(), wanted);
        if (lots < wanted) {
            Msg.err(p, buys ? (lots == 0 ? "Sold out." : "There are not that many left.") : "You don't have " + wanted * s.lot() + " of these.");
            MenuManager.refresh(p);
            return;
        }
        int items = lots * s.lot();
        if (room(buys ? p.getInventory() : chest, like) < items) {
            Msg.err(p, buys ? "You don't have room for that." : "The chest is full.");
            return;
        }
        long cents = ShopCatalog.total(s.price(buys), lots);
        if (cents <= 0) return;
        UUID u = p.getUniqueId();
        if (!busy.add(u)) return;
        // From here the items are in neither inventory. The database says whose they are until they arrive.
        take(buys ? chest : p.getInventory(), like, items);
        List<ItemStack> moving = stacks(like, items);
        String data = Inventories.encode(moving);
        long taxPercent = settings.getInt("chestshops.tax-percent");
        Tasks.db(plugin, db, () -> {
            ShopStore.Trade t = store.trade(s, u, p.getName(), buys, data, items, cents, taxPercent, economy.startingCents(), now());
            if (t.status() == ShopStore.Status.OK) {
                economy.refreshNow(u);
                economy.refreshNow(s.owner());
            }
            return t;
        }, t -> {
            busy.remove(u);
            boolean ok = t != null && t.status() == ShopStore.Status.OK;
            boolean toPlayer = ok == buys; // a refused trade goes back where it came from
            long hold = t == null ? 0 : t.hold();
            if (toPlayer) toPlayer(p, hold, moving, data);
            else toChest(s, hold, moving);
            if (!ok) {
                Msg.err(p, t == null ? "That didn't work (database error). Nothing was paid and the items went back."
                        : switch (t.status()) {
                            case CUSTOMER_POOR -> "You can't afford " + fmt(cents) + ".";
                            case OWNER_POOR -> s.ownerName() + " can't pay " + fmt(cents) + " right now.";
                            default -> buys ? "The owner can't take more money." : "You can't take more money.";
                        });
                return;
            }
            Msg.ok(p, buys ? "Bought " + items + "x " + s.label() + " for " + fmt(cents) + "." : "Sold " + items + "x " + s.label() + " for " + fmt(t.paid()) + ".");
            Player owner = Bukkit.getPlayer(s.owner());
            if (owner != null && settings.getBoolean("chestshops.notify")) {
                Msg.info(owner, p.getName() + (buys ? " bought " + items + "x " + s.label() + " for " + fmt(cents) + "." : " sold you " + items + "x " + s.label() + " for " + fmt(cents) + "."));
                db.async(() -> store.away(s.owner()));
            }
            if (MenuManager.isOpen(p)) MenuManager.refresh(p);
        });
    }

    private void toPlayer(Player p, long hold, List<ItemStack> items, String data) {
        if (p.isOnline() && !p.isDead() && busyElsewhere.apply(p) == null) {
            Inventories.giveOrDrop(p, items);
            if (hold > 0) db.async(() -> store.release(hold));
        } else if (hold > 0) {
            db.async(() -> store.deliver(hold, p.getUniqueId(), data, now()));
        } else {
            db.async(() -> store.keep(p.getUniqueId(), data, now()));
        }
    }

    private void toChest(ShopBook.Shop s, long hold, List<ItemStack> items) {
        Inventory chest = chest(s);
        List<ItemStack> left = chest == null ? items : new ArrayList<>(chest.addItem(items.stream().map(ItemStack::clone).toArray(ItemStack[]::new)).values());
        if (left.isEmpty()) {
            if (hold > 0) db.async(() -> store.release(hold));
            return;
        }
        String rest = Inventories.encode(left);
        if (hold > 0) db.async(() -> store.deliver(hold, s.owner(), rest, now()));
        else db.async(() -> store.keep(s.owner(), rest, now()));
        Player owner = Bukkit.getPlayer(s.owner());
        if (owner != null) Msg.info(owner, "Your shop chest was full, so some items wait in /collect.");
    }

    void joined(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        List<ShopBook.Shop> mine = book.of(p.getUniqueId());
        for (ShopBook.Shop s : mine) {
            if (s.ownerName().equals(p.getName())) continue;
            book.put(new ShopBook.Shop(s.id(), s.owner(), p.getName(), s.chest(), s.sign(), s.item(), s.label(), s.lot(), s.sell(), s.buy()));
            db.async(() -> store.rename(p.getUniqueId(), p.getName()));
        }
        if (mine.isEmpty() || !settings.getBoolean("chestshops.notify")) return;
        Tasks.db(plugin, db, () -> store.away(p.getUniqueId()), a -> {
            if (a == null || a.sold() + a.bought() == 0) return;
            List<String> parts = new ArrayList<>();
            if (a.sold() > 0) parts.add(a.sold() + (a.sold() == 1 ? " sale" : " sales") + " brought you " + fmt(a.earned()));
            if (a.bought() > 0) parts.add("you bought " + a.bought() + (a.bought() == 1 ? " time" : " times") + " for " + fmt(a.spent()));
            Msg.info(p, "Your chest shops while you were away: " + String.join(", ", parts) + ". /chestshop log");
        });
    }

    // ---- /chestshop

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            Msg.err(sender, "Only players can use chest shops.");
            return true;
        }
        switch (args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT)) {
            case "create" -> create(p, args);
            case "set" -> set(p, args);
            case "remove" -> {
                ShopBook.Shop s = looking(p);
                if (s == null) return true;
                close(s, s.owner().equals(p.getUniqueId()) ? null : p.getName());
                Msg.ok(p, "The shop is closed. The chest and what is in it stay.");
            }
            case "info" -> {
                Block b = p.getTargetBlockExact(6);
                ShopBook.Shop s = b == null ? null : at(b);
                if (s == null) Msg.err(p, "Look at the chest or the sign of a shop.");
                else Msg.info(p, "§f" + s.lot() + "x " + s.label() + "§7 by " + s.ownerName() + prices(s));
            }
            case "list" -> list(p);
            case "find" -> find(p, Lookup.rest(args, 1));
            case "log" -> sales(p);
            default -> help(p);
        }
        return true;
    }

    private void help(Player p) {
        Msg.info(p, "Hold what you want to trade, look at your chest and type /chestshop create sell <price> [amount]. With buy instead of sell you buy it from others.");
        Msg.info(p, "/chestshop set sell|buy <price or off> changes a price. Also remove, info, list, log" + (settings.getBoolean("chestshops.find") ? " and find <item>." : "."));
    }

    private String prices(ShopBook.Shop s) {
        return (s.sell() > 0 ? ", you buy for " + fmt(s.sell()) : "") + (s.buy() > 0 ? ", you sell for " + fmt(s.buy()) : "");
    }

    /** The shop the player looks at and may change; tells them when there is none. */
    private ShopBook.Shop looking(Player p) {
        Block b = p.getTargetBlockExact(6);
        ShopBook.Shop s = b == null ? null : at(b);
        if (s == null) Msg.err(p, "Look at the chest or the sign of your shop.");
        else if (!mayManage(p, s)) Msg.err(p, "That is the shop of " + s.ownerName() + ".");
        else return s;
        return null;
    }

    private void create(Player p, String[] args) {
        String way = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        OptionalLong price = args.length > 2 ? Money.parse(args[2]) : OptionalLong.empty();
        int lot = args.length > 3 && args[3].matches("\\d{1,2}") ? Integer.parseInt(args[3]) : args.length > 3 ? 0 : 1;
        if (!way.equals("sell") && !way.equals("buy") || price.isEmpty() || price.getAsLong() <= 0) {
            Msg.err(p, "Usage: /chestshop create sell|buy <price> [amount]. The price is for that amount.");
            return;
        }
        if (!p.hasPermission(CREATE)) {
            Msg.err(p, "You don't have permission to make a shop.");
            return;
        }
        String no = refusal(p);
        if (no != null) {
            Msg.err(p, no);
            return;
        }
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            Msg.err(p, "Hold the item the shop is for.");
            return;
        }
        if (lot < 1 || lot > hand.getMaxStackSize()) {
            Msg.err(p, "The amount must be between 1 and " + hand.getMaxStackSize() + " for this item.");
            return;
        }
        Block b = p.getTargetBlockExact(6);
        if (b != null && b.getState() instanceof Sign && b.getBlockData() instanceof WallSign w) b = b.getRelative(w.getFacing().getOppositeFace());
        if (b == null || !isChest(b.getType()) || !(b.getState() instanceof Container)) {
            Msg.err(p, "Look at the chest or barrel the shop should use.");
            return;
        }
        if (at(b) != null) {
            Msg.err(p, "That chest is a shop already.");
            return;
        }
        long max = settings.getInt("chestshops.max-per-player");
        if (book.of(p.getUniqueId()).size() >= max && !p.hasPermission(UNLIMITED)) {
            Msg.err(p, "You have " + max + " shops already. Remove one first.");
            return;
        }
        // Whoever protects land here, Cubora or another plugin, gets asked in the usual way: may this player open the chest and place a sign?
        PlayerInteractEvent open = new PlayerInteractEvent(p, Action.RIGHT_CLICK_BLOCK, null, b, BlockFace.UP, EquipmentSlot.HAND);
        Bukkit.getPluginManager().callEvent(open);
        if (open.useInteractedBlock() == Event.Result.DENY) {
            Msg.err(p, "You may not use this chest.");
            return;
        }
        BlockFace face = free(p, b);
        if (face == null) {
            Msg.err(p, "There is no room for the sign. Leave a side of the chest free.");
            return;
        }
        Block sign = b.getRelative(face);
        BlockState before = sign.getState();
        WallSign data = (WallSign) Material.OAK_WALL_SIGN.createBlockData();
        data.setFacing(face);
        sign.setBlockData(data, false);
        BlockPlaceEvent place = new BlockPlaceEvent(sign, before, b, new ItemStack(Material.OAK_SIGN), p, true, EquipmentSlot.HAND);
        Bukkit.getPluginManager().callEvent(place);
        if (place.isCancelled() || !place.canBuild()) {
            before.update(true, false);
            Msg.err(p, "You may not build here.");
            return;
        }
        ItemStack like = hand.clone();
        like.setAmount(1);
        long cost = p.hasPermission(UNLIMITED) ? 0 : settings.getInt("chestshops.create-cost") * 100;
        ShopBook.Shop s = new ShopBook.Shop(--lastDraft, p.getUniqueId(), p.getName(), spot(b), spot(sign), Inventories.encode(List.of(like)), name(like), lot,
                way.equals("sell") ? price.getAsLong() : 0, way.equals("buy") ? price.getAsLong() : 0);
        // Counts as a shop right away: until it is stored nobody else may take the sign or the chest.
        book.put(s);
        if (!busy.add(p.getUniqueId())) {
            book.remove(s.id());
            before.update(true, false);
            return;
        }
        Tasks.db(plugin, db, () -> {
            ShopBook.Shop made = store.create(s, cost, now());
            if (made != null) economy.refreshNow(s.owner());
            return new ShopBook.Shop[] {made};
        }, made -> {
            busy.remove(p.getUniqueId());
            book.remove(s.id());
            if (made == null || made[0] == null) {
                sign.setType(Material.AIR);
                Msg.err(p, made == null ? "That didn't work (database error)." : "A shop costs " + fmt(cost) + ", and you don't have that.");
                return;
            }
            add(made[0]);
            write(made[0]);
            Msg.ok(p, way.equals("sell") ? "Shop open: players buy " + lot + "x " + s.label() + " for " + fmt(s.sell()) + ". Put your stock in the chest."
                    : "Shop open: players sell you " + lot + "x " + s.label() + " for " + fmt(s.buy()) + ". Keep money in your account and room in the chest.");
        });
    }

    private static String name(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        String own = meta != null && meta.hasDisplayName() ? PlainTextComponentSerializer.plainText().serialize(meta.displayName()).replaceAll("[\\p{Cntrl}§]", "").strip() : "";
        String kind = RewardSpec.pretty(item.getType().name());
        // The kind stays readable, so a renamed stone can't pass for a diamond.
        return own.isEmpty() ? kind : kind + " \"" + (own.length() > 24 ? own.substring(0, 24) : own) + "\"";
    }

    /** The side for the sign: the one the player looks at, else the front, else any that is free. */
    private static BlockFace free(Player p, Block chest) {
        Set<BlockFace> tries = new LinkedHashSet<>();
        BlockFace seen = p.getTargetBlockFace(6);
        if (seen != null) tries.add(seen);
        if (chest.getBlockData() instanceof Directional d) tries.add(d.getFacing());
        tries.addAll(List.of(BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST));
        for (BlockFace f : tries) if (f.getModY() == 0 && f != BlockFace.SELF && chest.getRelative(f).getType().isAir()) return f;
        return null;
    }

    private void set(Player p, String[] args) {
        String way = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        String text = args.length > 2 ? args[2] : "";
        OptionalLong price = text.equalsIgnoreCase("off") ? OptionalLong.of(0) : Money.parse(text);
        if (!way.equals("sell") && !way.equals("buy") || price.isEmpty() || price.getAsLong() < 0 || price.getAsLong() == 0 && !text.equalsIgnoreCase("off")) {
            Msg.err(p, "Usage: /chestshop set sell|buy <price or off>, looking at your shop");
            return;
        }
        ShopBook.Shop s = looking(p);
        if (s == null) return;
        ShopBook.Shop next = way.equals("sell") ? s.priced(price.getAsLong(), s.buy()) : s.priced(s.sell(), price.getAsLong());
        String problem = ShopBook.problem(next.sell(), next.buy());
        if (problem != null) {
            Msg.err(p, problem);
            return;
        }
        book.put(next);
        write(next);
        db.async(() -> store.prices(next.id(), next.sell(), next.buy()));
        if (!s.owner().equals(p.getUniqueId())) audit.record(p.getName(), "chestshop.price", s.ownerName(), way + " " + text + ", " + where(s));
        Msg.ok(p, "Saved: " + next.lot() + "x " + next.label() + (next.sell() > 0 ? ", players buy for " + fmt(next.sell()) : "") + (next.buy() > 0 ? ", players sell for " + fmt(next.buy()) : "") + ".");
    }

    private void list(Player p) {
        List<ShopBook.Shop> mine = book.of(p.getUniqueId());
        if (mine.isEmpty()) Msg.info(p, "You have no shops. /chestshop help shows how to make one.");
        for (ShopBook.Shop s : mine) {
            Msg.info(p, "§f" + s.lot() + "x " + s.label() + "§7 at " + where(s) + (s.sell() > 0 ? ", players buy for " + fmt(s.sell()) : "") + (s.buy() > 0 ? ", players sell for " + fmt(s.buy()) : ""));
        }
    }

    private void find(Player p, String what) {
        if (!settings.getBoolean("chestshops.find") || what.isBlank()) {
            Msg.err(p, what.isBlank() ? "Usage: /chestshop find <item>" : "Looking for shops is switched off here.");
            return;
        }
        String wanted = what.toLowerCase(Locale.ROOT).replace('_', ' ');
        var at = p.getLocation();
        Comparator<ShopBook.Shop> near = Comparator.comparingDouble(s -> Math.hypot(s.chest().x() - at.getX(), s.chest().z() - at.getZ()));
        List<ShopBook.Shop> found = book.all().stream().filter(s -> s.id() > 0 && s.chest().world().equals(p.getWorld().getName()) && s.label().toLowerCase(Locale.ROOT).contains(wanted))
                .sorted(near).limit(FOUND).toList();
        if (found.isEmpty()) Msg.info(p, "No shop in this world trades that.");
        for (ShopBook.Shop s : found) {
            Msg.info(p, "§f" + s.lot() + "x " + s.label() + "§7 by " + s.ownerName() + prices(s) + ", at " + s.chest().x() + " " + s.chest().y() + " " + s.chest().z());
        }
    }

    private void sales(Player p) {
        Tasks.db(plugin, db, () -> store.sales(p.getUniqueId(), 15), rows -> {
            if (rows == null || rows.isEmpty()) {
                Msg.info(p, "Nobody has used your shops yet.");
                return;
            }
            for (ShopStore.Sale s : rows) {
                Msg.info(p, Durations.format(now() - s.at()) + " ago: " + s.other() + (s.customerBought() ? " bought " : " sold you ") + s.items() + "x " + s.label() + " for " + fmt(s.cents()));
            }
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        Set<String> out = new LinkedHashSet<>();
        if (args.length == 1) out.addAll(List.of("create", "set", "remove", "info", "list", "find", "log", "help"));
        else if (args.length == 2 && (args[0].equalsIgnoreCase("create") || args[0].equalsIgnoreCase("set"))) out.addAll(List.of("sell", "buy"));
        else if (args.length == 2 && args[0].equalsIgnoreCase("find")) for (ShopBook.Shop s : book.all()) out.add(s.label());
        else if (args.length == 3 && args[0].equalsIgnoreCase("set")) out.add("off");
        return Lookup.matching(out, args);
    }
}
