package com.mcserver.discordbot.game.shop;

import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.economy.EconomyService;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.util.Inventories;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The {@code shop} module: a server shop read from {@code gameplay.shop.items}. {@code /shop} opens a menu (left-click
 * buys one, shift-left a stack, right-click sells one, shift-right sells all of that item); {@code /sell hand|all}
 * sells without the menu. Money moves through the ledger ({@code SHOP_BUY} / {@code SHOP_SELL}).
 *
 * <p>Ordering keeps items and money consistent: a purchase takes the money first and hands the items over only once
 * the ledger said yes (refunded if the buyer left meanwhile); a sale takes the items first and gives them back if the
 * payment fails. Only plain items sell (no names, enchantments or damage), so a worn tool never sells at full price.
 */
public final class ShopModule implements CommandExecutor, TabCompleter {

    private final Plugin plugin;
    private final GameConfig config;
    private final SettingsService settings;
    private final EconomyService economy;
    private final Set<UUID> busy = ConcurrentHashMap.newKeySet();
    private List<String> lastErrors = List.of();

    public ShopModule(Plugin plugin, GameConfig config, SettingsService settings, EconomyService economy) {
        this.plugin = plugin;
        this.config = config;
        this.settings = settings;
        this.economy = economy;
    }

    private String fmt(long cents) {
        return Money.format(cents, config.currencySymbol());
    }

    /** The shop as configured right now; problems are logged once per change. */
    List<ShopCatalog.Item> catalog() {
        ShopCatalog.Parsed parsed = ShopCatalog.parse(config.strings("shop.items"), ShopModule::isItem);
        if (!parsed.errors().equals(lastErrors)) {
            lastErrors = parsed.errors();
            for (String error : parsed.errors()) plugin.getLogger().warning("Shop item skipped: " + error);
        }
        return parsed.items();
    }

    private static boolean isItem(String name) {
        Material m = Material.matchMaterial(name);
        return m != null && m.isItem() && !m.isAir();
    }

    /** Module start: report config problems straight away rather than on first use. */
    public void start() {
        lastErrors = List.of();
        catalog();
    }

    public void clear() {
        busy.clear();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can use the shop.");
            return true;
        }
        if (command.getName().equalsIgnoreCase("sell")) {
            String mode = args.length == 0 ? "hand" : args[0].toLowerCase(Locale.ROOT);
            if (mode.equals("hand")) sellHand(player);
            else if (mode.equals("all")) sellAll(player);
            else Msg.info(sender, "Usage: /sell hand | /sell all");
            return true;
        }
        if (catalog().isEmpty()) {
            Msg.err(sender, "The shop has nothing for sale yet.");
            return true;
        }
        MenuManager.open(player, MenuManager.paged("Server shop", () -> entries(player)));
        return true;
    }

    private List<MenuManager.Entry> entries(Player player) {
        long tax = settings.getInt("shop.sell-tax-percent");
        boolean buying = settings.getBoolean("shop.buy");
        boolean selling = settings.getBoolean("shop.sell");
        List<MenuManager.Entry> out = new ArrayList<>();
        for (ShopCatalog.Item item : catalog()) {
            Material material = Material.matchMaterial(item.material());
            List<String> lore = new ArrayList<>();
            if (buying && item.buyable()) lore.add("§7Buy: §a" + fmt(item.buyCents()) + " §8(left-click 1, shift 64)");
            if (selling && item.sellable()) {
                long net = item.sellCents() - ShopCatalog.tax(item.sellCents(), tax);
                lore.add("§7Sell: §e" + fmt(net) + " §8(right-click 1, shift all)");
            }
            if (lore.isEmpty()) continue;
            lore.add("§7You have §f" + count(player.getInventory(), material));
            out.add(new MenuManager.Entry(Items.make(material, 1, "§f" + pretty(item.material()), lore), e -> click(player, item, e)));
        }
        return out;
    }

    private void click(Player player, ShopCatalog.Item item, InventoryClickEvent event) {
        if (!settings.isModuleEnabled("shop")) {
            // A menu opened before the module was switched off must not keep trading.
            MenuManager.close(player);
            Msg.err(player, "The shop is closed.");
            return;
        }
        Material material = Material.matchMaterial(item.material());
        if (material == null) return;
        if (event.isLeftClick()) buy(player, item, material, event.isShiftClick() ? material.getMaxStackSize() : 1);
        else if (event.isRightClick()) {
            int amount = event.isShiftClick() ? count(player.getInventory(), material) : 1;
            sell(player, List.of(new Sale(item, material, amount)));
        }
    }

    private void buy(Player player, ShopCatalog.Item item, Material material, int amount) {
        if (!settings.getBoolean("shop.buy") || !item.buyable()) {
            Msg.err(player, "That item can't be bought here.");
            return;
        }
        if (!player.hasPermission("minecord.shop")) {
            Msg.err(player, "You don't have permission to use the shop.");
            return;
        }
        long cost = ShopCatalog.total(item.buyCents(), amount);
        if (cost <= 0) return;
        List<ItemStack> goods = List.of(new ItemStack(material, amount));
        if (!Inventories.canFit(player, goods)) {
            Msg.err(player, "Make room in your inventory first.");
            return;
        }
        UUID id = player.getUniqueId();
        if (!busy.add(id)) return;
        String note = amount + "x " + item.material();
        economy.withdrawAsync(id, cost, "SHOP_BUY", note, ok -> {
            busy.remove(id);
            if (!ok) {
                Msg.err(player, "You can't afford " + fmt(cost) + ".");
                return;
            }
            if (!player.isOnline()) {
                economy.depositAsync(id, cost, "SHOP_REFUND", "system", note + " (buyer left)", r -> { });
                return;
            }
            Inventories.giveOrDrop(player, goods);
            Msg.ok(player, "Bought " + amount + " " + pretty(item.material()) + " for " + fmt(cost) + ".");
            if (MenuManager.isOpen(player)) MenuManager.refresh(player);
        });
    }

    private record Sale(ShopCatalog.Item item, Material material, int amount) { }

    private void sellHand(Player player) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        ShopCatalog.Item item = find(hand.getType());
        if (hand.getType().isAir() || item == null || !item.sellable()) {
            Msg.err(player, "The shop doesn't buy what you're holding.");
            return;
        }
        if (!plain(hand)) {
            Msg.err(player, "Only plain items sell (no names, enchantments or damage).");
            return;
        }
        sell(player, List.of(new Sale(item, hand.getType(), hand.getAmount())));
    }

    private void sellAll(Player player) {
        List<Sale> sales = new ArrayList<>();
        for (ShopCatalog.Item item : catalog()) {
            if (!item.sellable()) continue;
            Material material = Material.matchMaterial(item.material());
            int have = count(player.getInventory(), material);
            if (have > 0) sales.add(new Sale(item, material, have));
        }
        if (sales.isEmpty()) {
            Msg.err(player, "You have nothing the shop buys.");
            return;
        }
        sell(player, sales);
    }

    private void sell(Player player, List<Sale> sales) {
        if (!settings.getBoolean("shop.sell")) {
            Msg.err(player, "The shop isn't buying anything right now.");
            return;
        }
        if (!player.hasPermission("minecord.shop.sell")) {
            Msg.err(player, "You don't have permission to sell to the shop.");
            return;
        }
        UUID id = player.getUniqueId();
        if (!busy.add(id)) return;
        long gross = 0;
        int count = 0;
        List<ItemStack> taken = new ArrayList<>();
        StringBuilder note = new StringBuilder();
        for (Sale sale : sales) {
            if (!sale.item().sellable() || sale.amount() <= 0) continue;
            int removed = remove(player.getInventory(), sale.material(), sale.amount());
            if (removed <= 0) continue;
            long value = ShopCatalog.total(sale.item().sellCents(), removed);
            if (value < 0 || gross + value > Money.MAX_CENTS) {
                Inventories.giveOrDrop(player, List.of(new ItemStack(sale.material(), removed)));
                continue;
            }
            taken.add(new ItemStack(sale.material(), removed));
            gross += value;
            count += removed;
            if (note.length() < 150) note.append(note.length() == 0 ? "" : ", ").append(removed).append("x ").append(sale.item().material());
        }
        if (gross <= 0) {
            busy.remove(id);
            Msg.err(player, "You have nothing the shop buys.");
            return;
        }
        long tax = ShopCatalog.tax(gross, settings.getInt("shop.sell-tax-percent"));
        long net = gross - tax;
        int sold = count;
        String detail = note + (tax > 0 ? " (tax " + tax + " cents)" : "");
        if (net <= 0) {
            busy.remove(id);
            Msg.ok(player, "Sold " + sold + " items; the tax took all " + fmt(gross) + ".");
            return;
        }
        economy.depositAsync(id, net, "SHOP_SELL", "system", detail, result -> {
            busy.remove(id);
            if (result == null || !result.ok()) {
                if (player.isOnline()) Inventories.giveOrDrop(player, taken);
                Msg.err(player, "The sale failed, so your items were given back.");
                return;
            }
            Msg.ok(player, "Sold " + sold + " items for " + fmt(net) + (tax > 0 ? " §7(" + fmt(tax) + " tax)" : "") + "§a.");
            if (MenuManager.isOpen(player)) MenuManager.refresh(player);
        });
    }

    private ShopCatalog.Item find(Material material) {
        for (ShopCatalog.Item item : catalog()) if (item.material().equals(material.name())) return item;
        return null;
    }

    private static boolean plain(ItemStack stack) {
        return stack != null && stack.isSimilar(new ItemStack(stack.getType()));
    }

    private static int count(PlayerInventory inventory, Material material) {
        if (material == null) return 0;
        int n = 0;
        for (ItemStack stack : inventory.getStorageContents()) if (stack != null && stack.getType() == material && plain(stack)) n += stack.getAmount();
        return n;
    }

    /** Removes up to {@code amount} plain items of {@code material} from storage slots; returns how many. */
    private static int remove(PlayerInventory inventory, Material material, int amount) {
        int left = amount;
        ItemStack[] contents = inventory.getStorageContents();
        for (int i = 0; i < contents.length && left > 0; i++) {
            ItemStack stack = contents[i];
            if (stack == null || stack.getType() != material || !plain(stack)) continue;
            int take = Math.min(left, stack.getAmount());
            if (take == stack.getAmount()) contents[i] = null;
            else stack.setAmount(stack.getAmount() - take);
            left -= take;
        }
        inventory.setStorageContents(contents);
        return amount - left;
    }

    static String pretty(String material) {
        String[] words = material.toLowerCase(Locale.ROOT).split("_");
        StringBuilder out = new StringBuilder();
        for (String w : words) {
            if (w.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return out.toString();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!command.getName().equalsIgnoreCase("sell") || args.length != 1) return List.of();
        String p = args[0].toLowerCase(Locale.ROOT);
        return List.of("hand", "all").stream().filter(s -> s.startsWith(p)).toList();
    }
}
