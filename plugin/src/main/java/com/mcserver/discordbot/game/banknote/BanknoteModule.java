package com.mcserver.discordbot.game.banknote;

import com.mcserver.discordbot.OldName;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.util.Inventories;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The {@code banknotes} module: {@code /withdraw <amount>} turns money into a paper note that can be handed over,
 * traded or stored; right-clicking a note pays it into the clicker's balance. The listener is the module.
 */
public final class BanknoteModule implements CommandExecutor, TabCompleter, Listener {

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final SettingsService settings;
    private final BanknoteStore store;
    private final NamespacedKey key;
    private final Set<UUID> busy = ConcurrentHashMap.newKeySet();

    public BanknoteModule(Plugin plugin, Database db, GameConfig config, SettingsService settings, BanknoteStore store) {
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.settings = settings;
        this.store = store;
        this.key = new NamespacedKey(plugin, "banknote");
    }

    private String fmt(long cents) {
        return Money.format(cents, config.currencySymbol());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can write banknotes.");
            return true;
        }
        if (args.length != 1) {
            Msg.info(sender, "Usage: /withdraw <amount> - turns money into a banknote. Right-click a note to cash it.");
            return true;
        }
        OptionalLong parsed = Money.parse(args[0]);
        if (parsed.isEmpty()) {
            Msg.err(sender, "That isn't a valid amount. Use a positive number like 50, 12.50 or 2k.");
            return true;
        }
        long cents = parsed.getAsLong();
        long min = Math.max(1, settings.getInt("banknotes.min-amount") * 100);
        long max = settings.getInt("banknotes.max-amount") * 100;
        if (cents < min || cents > max) {
            Msg.err(sender, "A banknote must be between " + fmt(min) + " and " + fmt(max) + ".");
            return true;
        }
        if (!Inventories.canFit(player, List.of(new ItemStack(Material.PAPER)))) {
            Msg.err(sender, "Make room in your inventory first.");
            return true;
        }
        UUID id = player.getUniqueId();
        if (!busy.add(id)) return true;
        String noteId = UUID.randomUUID().toString();
        long now = Instant.now().getEpochSecond();
        Tasks.db(plugin, db, () -> store.issue(noteId, id, cents, now), result -> {
            busy.remove(id);
            if (result == null) {
                Msg.err(sender, "Could not write the note (database error). Nothing was taken.");
                return;
            }
            if (!result.ok()) {
                Msg.err(sender, "You only have " + fmt(Math.max(0, result.balanceAfter())) + ".");
                return;
            }
            if (!player.isOnline()) {
                // They left before the note could be handed over: cash it straight back so the money is not stranded.
                db.async(() -> store.redeem(noteId, id, Instant.now().getEpochSecond()));
                return;
            }
            Inventories.giveOrDrop(player, List.of(note(noteId, cents, player.getName())));
            Msg.ok(sender, "Wrote a banknote for " + fmt(cents) + ". You have " + fmt(result.balanceAfter()) + " left.");
        });
        return true;
    }

    private ItemStack note(String noteId, long cents, String issuer) {
        ItemStack item = Items.make(Material.PAPER, "§aBanknote: " + fmt(cents),
                "§7Written by " + issuer, "§7Right-click to cash it in.", "§8" + noteId.substring(0, 8));
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, noteId);
        item.setItemMeta(meta);
        return item;
    }

    private String noteId(ItemStack item) {
        if (item == null || item.getType() != Material.PAPER || !item.hasItemMeta()) return null;
        return OldName.get(item.getItemMeta().getPersistentDataContainer(), key, PersistentDataType.STRING);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        String noteId = noteId(event.getItem());
        if (noteId == null) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (!player.hasPermission("cubora.banknote.redeem")) {
            Msg.err(player, "You don't have permission to cash banknotes.");
            return;
        }
        UUID id = player.getUniqueId();
        if (!busy.add(id)) return;
        long now = Instant.now().getEpochSecond();
        Tasks.db(plugin, db, () -> store.redeem(noteId, id, now), result -> {
            busy.remove(id);
            if (result == null) {
                Msg.err(player, "Could not cash the note (database error). Keep it and try again.");
                return;
            }
            switch (result.status()) {
                case OK -> {
                    removeNote(player, noteId);
                    Msg.ok(player, "Cashed a banknote for " + fmt(result.amount()) + ". Balance: " + fmt(result.balanceAfter()) + ".");
                }
                case ALREADY_REDEEMED, UNKNOWN -> {
                    removeNote(player, noteId);
                    Msg.err(player, "That banknote is no longer valid, so it was removed.");
                }
                case RECEIVER_FULL -> Msg.err(player, "Your balance is full. Keep the note for later.");
                default -> Msg.err(player, "That didn't work.");
            }
        });
    }

    /** Removes the note with this id from wherever it is in the inventory now; the database already decided it is spent. */
    private void removeNote(Player player, String noteId) {
        if (!player.isOnline()) return;
        ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            if (noteId.equals(noteId(contents[i]))) {
                ItemStack stack = contents[i];
                if (stack.getAmount() > 1) stack.setAmount(stack.getAmount() - 1);
                else player.getInventory().setItem(i, null);
                return;
            }
        }
    }

    public void clear() {
        busy.clear();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return List.of();
    }
}
