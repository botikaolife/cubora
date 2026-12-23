package com.mcserver.discordbot.game.trade;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.economy.EconomyService;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.util.Inventories;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.Msg;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Player-to-player trading.
 *
 * Safety model:
 * <ul>
 *   <li>Offered items leave the player's inventory and live only in the session. Each change first saves the
 *       player's data (the inventory without the item), then writes an escrow row, so a crash can lose the item for
 *       a moment but never leaves a copy in the saved inventory <em>and</em> in escrow. Rows are handed back on the
 *       player's next join.</li>
 *   <li>Any change to either offer or money un-readies both sides and cancels the countdown.</li>
 *   <li>Completion runs in one main-thread step: re-validate players and space, save both players, then one SQL
 *       transaction moves the money <em>and</em> rewrites the escrow rows to what each side is owed. Only then are
 *       items handed over, both players saved, and the rows deleted. A crash at any point either rolls the trade
 *       back or delivers it on next join. Anything that fails before the commit returns every item to its owner.</li>
 *   <li>Closing the window, quitting, dying or a server stop cancels the trade and returns everything (on death the
 *       offered items drop with the rest of the inventory, as if they had never left it).</li>
 *   <li>Only plain left/right/shift clicks do anything; hotkeys, drops, double-clicks and drags are cancelled.</li>
 * </ul>
 */
public final class TradeManager implements Listener {

    private static final int LEFT_COL_MAX = 3;      // columns 0-3: your offer
    private static final int RIGHT_COL_MIN = 5;     // columns 5-8: their offer
    private static final int SLOT_YOUR_MONEY = 45;     // click: clear the offer
    private static final int SLOT_MONEY_MINUS = 46;
    private static final int SLOT_MONEY_PLUS = 47;
    private static final int SLOT_READY = 48;
    private static final int SLOT_CANCEL = 49;
    private static final int SLOT_THEIR_STATUS = 51;
    private static final int SLOT_THEIR_MONEY = 53;

    private static final class View implements InventoryHolder {
        final TradeSession session;
        final UUID viewer;
        Inventory inventory;

        View(TradeSession session, UUID viewer) {
            this.session = session;
            this.viewer = viewer;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private record Invite(UUID from, UUID to, BukkitTask expiry) { }

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final EconomyService economy;
    private final TradeEscrowStore escrow;
    private static final OfferOps<ItemStack> OPS = new OfferOps<>(new OfferOps.Stacks<>() {
        @Override public boolean similar(ItemStack a, ItemStack b) { return a.isSimilar(b); }
        @Override public int amount(ItemStack s) { return s.getAmount(); }
        @Override public void setAmount(ItemStack s, int amount) { s.setAmount(amount); }
        @Override public int maxSize(ItemStack s) { return s.getMaxStackSize(); }
        @Override public ItemStack copy(ItemStack s) { return s.clone(); }
    });
    /** The player whose window is being closed right now: never call closeInventory() for them from inside the close event. */
    private UUID closing;
    private final Map<UUID, TradeSession> sessions = new HashMap<>();
    private final Map<UUID, Invite> invitesBySender = new HashMap<>();

    public TradeManager(Plugin plugin, Database db, GameConfig config, EconomyService economy) {
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.economy = economy;
        this.escrow = new TradeEscrowStore(db);
    }

    /** Players whose items belong to different worlds. */
    public void apart(java.util.function.BiPredicate<Player, Player> rule) {
        apart = rule;
    }

    private java.util.function.BiPredicate<Player, Player> apart = (a, b) -> false;

    // ---- invitations

    public void invite(Player from, Player to) {
        if (from.getUniqueId().equals(to.getUniqueId())) {
            Msg.err(from, "You can't trade with yourself.");
            return;
        }
        if (sessions.containsKey(from.getUniqueId()) || sessions.containsKey(to.getUniqueId())) {
            Msg.err(from, "One of you is already in a trade.");
            return;
        }
        if (apart.test(from, to)) {
            Msg.err(from, "You and " + to.getName() + " are in different worlds, and every world has its own items.");
            return;
        }
        if (tooFar(from, to)) {
            Msg.err(from, "You must be within " + (int) config.decimal("trade.max-distance", 0) + " blocks of " + to.getName() + " to trade.");
            return;
        }
        cancelInvite(from.getUniqueId());
        int timeout = Math.max(5, config.integer("trade.request-timeout-seconds", 60));
        BukkitTask expiry = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Invite stale = invitesBySender.get(from.getUniqueId());
            if (stale != null && stale.to().equals(to.getUniqueId())) {
                invitesBySender.remove(from.getUniqueId());
                Msg.info(from, "Your trade request to " + to.getName() + " expired.");
            }
        }, timeout * 20L);
        invitesBySender.put(from.getUniqueId(), new Invite(from.getUniqueId(), to.getUniqueId(), expiry));
        Msg.ok(from, "Trade request sent to " + to.getName() + ".");
        Msg.info(to, from.getName() + " wants to trade. Use §a/trade accept " + from.getName() + "§7 or §c/trade deny " + from.getName() + "§7.");
    }

    /** {@code trade.max-distance}: checked when inviting and again at completion, so teleporting away mid-trade does not get around it. */
    private boolean tooFar(Player a, Player b) {
        double maxDistance = config.decimal("trade.max-distance", 0);
        if (maxDistance <= 0 || a.hasPermission("minecord.trade.bypass-distance")) return false; // a = the one who sent the request
        return a.getWorld() != b.getWorld() || a.getLocation().distance(b.getLocation()) > maxDistance;
    }

    private void cancelInvite(UUID sender) {
        Invite old = invitesBySender.remove(sender);
        if (old != null) old.expiry().cancel();
    }

    public void accept(Player receiver, String fromName) {
        Invite found = null;
        for (Invite i : invitesBySender.values()) {
            if (!i.to().equals(receiver.getUniqueId())) continue;
            Player s = Bukkit.getPlayer(i.from());
            if (s != null && (fromName == null || s.getName().equalsIgnoreCase(fromName))) found = i;
        }
        if (found == null) {
            Msg.err(receiver, "You have no trade request" + (fromName != null ? " from " + fromName : "") + ".");
            return;
        }
        cancelInvite(found.from());
        Player sender = Bukkit.getPlayer(found.from());
        if (sender == null || apart.test(sender, receiver) || sessions.containsKey(sender.getUniqueId()) || sessions.containsKey(receiver.getUniqueId())) {
            Msg.err(receiver, "That trade can't start right now.");
            return;
        }
        open(sender, receiver);
    }

    public void deny(Player receiver, String fromName) {
        for (Invite i : new ArrayList<>(invitesBySender.values())) {
            if (!i.to().equals(receiver.getUniqueId())) continue;
            Player s = Bukkit.getPlayer(i.from());
            if (fromName != null && (s == null || !s.getName().equalsIgnoreCase(fromName))) continue;
            cancelInvite(i.from());
            Msg.info(receiver, "Trade request denied.");
            if (s != null) Msg.err(s, receiver.getName() + " denied your trade request.");
            return;
        }
        Msg.err(receiver, "You have no trade request to deny.");
    }

    public void cancelCommand(Player player) {
        TradeSession session = sessions.get(player.getUniqueId());
        if (session != null) {
            cancel(session, player.getName() + " cancelled the trade.");
            return;
        }
        if (invitesBySender.containsKey(player.getUniqueId())) {
            cancelInvite(player.getUniqueId());
            Msg.ok(player, "Trade request cancelled.");
        } else {
            Msg.err(player, "You have nothing to cancel.");
        }
    }

    // ---- session lifecycle

    private void open(Player pa, Player pb) {
        TradeSession session = new TradeSession(pa.getUniqueId(), pb.getUniqueId());
        sessions.put(pa.getUniqueId(), session);
        sessions.put(pb.getUniqueId(), session);
        for (Player p : List.of(pa, pb)) {
            View view = new View(session, p.getUniqueId());
            view.inventory = Bukkit.createInventory(view, 54, Component.text("Trade with " + (p == pa ? pb : pa).getName()));
            views.put(p.getUniqueId(), view);
        }
        render(session);
        pa.openInventory(views.get(pa.getUniqueId()).inventory);
        pb.openInventory(views.get(pb.getUniqueId()).inventory);
    }

    private final Map<UUID, View> views = new HashMap<>();

    /**
     * {@code /trade money <amount>}. The window's +/- buttons are the normal way (a vanilla client cannot type in chat
     * while a container is open); this stays for clients that can.
     */
    public void setMoney(Player player, long cents) {
        TradeSession s = sessions.get(player.getUniqueId());
        if (s == null || s.state != TradeSession.State.OPEN && s.state != TradeSession.State.COUNTDOWN) {
            Msg.err(player, "You aren't in a trade.");
            return;
        }
        if (cents > 0 && !config.economyEnabled()) {
            Msg.err(player, "The economy is turned off, so money can't be traded.");
            return;
        }
        Long balance = economy.balanceIfAvailable(player.getUniqueId());
        if (cents > Money.MAX_CENTS || balance != null && balance < cents) {
            Msg.err(player, balance != null && balance < cents
                    ? "You only have " + Money.format(balance, config.currencySymbol()) + "."
                    : "That is more than can be traded.");
            return;
        }
        s.setMoney(player.getUniqueId(), cents);
        resetReadiness(s);
        Msg.ok(player, cents == 0 ? "Money offer removed." : "Offering " + Money.format(cents, config.currencySymbol()) + ".");
    }

    public boolean isTrading(UUID uuid) {
        return sessions.containsKey(uuid);
    }

    /** Anything about the deal changed: stop the countdown, un-ready both sides, redraw both windows. */
    private void resetReadiness(TradeSession s) {
        if (s.countdownTask != null) {
            s.countdownTask.cancel();
            s.countdownTask = null;
        }
        s.state = TradeSession.State.OPEN;
        s.unreadyBoth();
        render(s);
    }

    /** {@code who} changed their own items: reset readiness and persist that player's side (only theirs changed). */
    private void offerChanged(TradeSession s, UUID who) {
        resetReadiness(s);
        // Save the player first (inventory already lacks the item), then the escrow row: see the class doc for why this order.
        Player p = Bukkit.getPlayer(who);
        if (p != null) p.saveData();
        saveEscrow(who, s);
    }

    private void saveEscrow(UUID uuid, TradeSession s) {
        List<ItemStack> items = TradeSession.items(s.offerOf(uuid));
        String uid = uuid.toString();
        if (items.isEmpty()) {
            db.async(() -> escrow.delete(uid));
            return;
        }
        String data = Inventories.encode(items);
        long now = Instant.now().getEpochSecond();
        db.async(() -> escrow.put(uid, data, now));
    }

    private void clearEscrow(UUID uuid) {
        String uid = uuid.toString();
        db.async(() -> escrow.delete(uid));
    }

    // ---- rendering

    private void render(TradeSession s) {
        for (UUID uuid : List.of(s.a, s.b)) {
            View view = views.get(uuid);
            if (view == null) continue;
            Inventory inv = view.inventory;
            ItemStack[] mine = s.offerOf(uuid);
            ItemStack[] theirs = s.offerOf(s.other(uuid));
            for (int row = 0; row < 5; row++) {
                for (int col = 0; col < 4; col++) {
                    inv.setItem(row * 9 + col, mine[row * 4 + col]);
                    inv.setItem(row * 9 + RIGHT_COL_MIN + col, theirs[row * 4 + col]);
                }
                inv.setItem(row * 9 + 4, Items.make(Material.BLACK_STAINED_GLASS_PANE, " "));
            }
            for (int slot = 45; slot < 54; slot++) inv.setItem(slot, Items.filler());
            String symbol = config.currencySymbol();
            if (config.economyEnabled()) {
                inv.setItem(SLOT_YOUR_MONEY, Items.make(Material.GOLD_NUGGET, "§6Your money offer: §f" + Money.format(s.moneyOf(uuid), symbol),
                        "§7Click to remove your money offer"));
                inv.setItem(SLOT_MONEY_MINUS, Items.make(Material.RED_CONCRETE, "§cOffer less",
                        "§7Left click: §f" + Money.format(TradeMoney.step(false, false), symbol),
                        "§7Right click: §f" + Money.format(TradeMoney.step(true, false), symbol),
                        "§7Shift + left: §f" + Money.format(TradeMoney.step(false, true), symbol),
                        "§7Shift + right: §f" + Money.format(TradeMoney.step(true, true), symbol)));
                inv.setItem(SLOT_MONEY_PLUS, Items.make(Material.LIME_CONCRETE, "§aOffer more",
                        "§7Left click: §f" + Money.format(TradeMoney.step(false, false), symbol),
                        "§7Right click: §f" + Money.format(TradeMoney.step(true, false), symbol),
                        "§7Shift + left: §f" + Money.format(TradeMoney.step(false, true), symbol),
                        "§7Shift + right: §f" + Money.format(TradeMoney.step(true, true), symbol)));
                inv.setItem(SLOT_THEIR_MONEY, Items.make(Material.GOLD_INGOT, "§6Their money offer: §f" + Money.format(s.moneyOf(s.other(uuid)), symbol)));
            } else {
                inv.setItem(SLOT_YOUR_MONEY, Items.make(Material.GRAY_DYE, "§7Money can't be traded", "§7The economy is turned off."));
            }
            boolean myReady = s.readyOf(uuid);
            String countdown = s.state == TradeSession.State.COUNTDOWN ? " §7(completing in " + s.countdown + "s)" : "";
            inv.setItem(SLOT_READY, myReady
                    ? Items.make(Material.LIME_DYE, "§aYou are ready" + countdown, "§7Click to take it back")
                    : Items.make(Material.GRAY_DYE, "§eClick when you are happy with the trade"));
            inv.setItem(SLOT_CANCEL, Items.make(Material.BARRIER, "§cCancel trade"));
            inv.setItem(SLOT_THEIR_STATUS, s.readyOf(s.other(uuid))
                    ? Items.make(Material.LIME_STAINED_GLASS_PANE, "§aThey are ready")
                    : Items.make(Material.RED_STAINED_GLASS_PANE, "§cThey are not ready"));
        }
    }

    // ---- clicking

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof View view) || !(event.getWhoClicked() instanceof Player player)) return;
        TradeSession s = view.session;
        event.setCancelled(true);
        if (s.state == TradeSession.State.FINALIZING || s.state == TradeSession.State.DONE) return;
        // Only plain clicks act. Number keys, offhand swap, drop keys, double-click (collect to cursor), middle and
        // creative clicks are cancelled above and ignored here, so none of them can reach into the offers or the cursor.
        ClickType click = event.getClick();
        if (click != ClickType.LEFT && click != ClickType.RIGHT && click != ClickType.SHIFT_LEFT && click != ClickType.SHIFT_RIGHT) return;
        UUID me = player.getUniqueId();

        if (event.getClickedInventory() != top) {
            // Own inventory: shift-click sends the stack into the offer. Everything else in there is ignored.
            ItemStack current = event.getCurrentItem();
            if (click.isShiftClick() && current != null && !current.getType().isAir()
                    && event.getClickedInventory() == event.getView().getBottomInventory()) {
                ItemStack rest = OPS.shiftIn(s.offerOf(me), current);
                int placed = current.getAmount() - (rest == null ? 0 : rest.getAmount());
                if (placed > 0) {
                    event.setCurrentItem(rest);
                    offerChanged(s, me);
                }
            }
            return;
        }

        int slot = event.getSlot();
        if (slot == SLOT_CANCEL) {
            cancel(s, player.getName() + " cancelled the trade.");
            return;
        }
        if (slot == SLOT_READY) {
            toggleReady(s, me);
            return;
        }
        if (slot == SLOT_YOUR_MONEY || slot == SLOT_MONEY_MINUS || slot == SLOT_MONEY_PLUS) {
            moneyClick(s, player, slot, click);
            return;
        }
        int col = slot % 9;
        int row = slot / 9;
        if (row > 4 || col > LEFT_COL_MAX) return; // buttons, divider and their side are read-only
        int index = row * 4 + col;
        ItemStack[] offer = s.offerOf(me);

        if (click.isShiftClick()) {
            ItemStack out = OPS.shiftOut(offer, index);
            if (out != null) {
                Inventories.giveOrDrop(player, List.of(out));
                offerChanged(s, me);
            }
            return;
        }
        ItemStack held = event.getCursor();
        ItemStack cursor = held == null || held.getType().isAir() ? null : held.clone();
        OfferOps.Result<ItemStack> result = OPS.click(offer, index, cursor, click.isRightClick());
        if (result.changed()) {
            player.setItemOnCursor(result.cursor());
            offerChanged(s, me);
        }
    }

    private void moneyClick(TradeSession s, Player player, int slot, ClickType click) {
        if (!config.economyEnabled()) {
            Msg.err(player, "The economy is turned off, so money can't be traded.");
            return;
        }
        UUID me = player.getUniqueId();
        long current = s.moneyOf(me);
        long next;
        if (slot == SLOT_YOUR_MONEY) {
            next = 0;
        } else {
            long step = TradeMoney.step(click.isRightClick(), click.isShiftClick());
            Long balance = economy.balanceIfAvailable(me);
            long cap = balance == null ? Money.MAX_CENTS : balance;
            next = TradeMoney.adjust(current, slot == SLOT_MONEY_PLUS ? step : -step, cap);
            if (next == current && slot == SLOT_MONEY_PLUS && balance != null && current >= balance) {
                Msg.err(player, "You only have " + Money.format(balance, config.currencySymbol()) + ".");
            }
        }
        if (next == current) return;
        s.setMoney(me, next);
        resetReadiness(s); // money is not escrowed: it only moves at completion, in one transaction
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof View) event.setCancelled(true);
    }

    private void toggleReady(TradeSession s, UUID me) {
        if (s.state == TradeSession.State.COUNTDOWN) {
            resetReadiness(s); // un-readying during the countdown stops it
            return;
        }
        s.setReady(me, !s.readyOf(me));
        if (!s.bothReady()) {
            render(s);
            return;
        }
        s.state = TradeSession.State.COUNTDOWN;
        s.countdown = Math.max(1, config.integer("trade.countdown-seconds", 3));
        render(s);
        s.countdownTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (s.state != TradeSession.State.COUNTDOWN) return;
            s.countdown--;
            if (s.countdown <= 0) {
                s.countdownTask.cancel();
                s.countdownTask = null;
                complete(s);
            } else {
                render(s);
            }
        }, 20L, 20L);
    }

    // ---- finishing

    private void complete(TradeSession s) {
        s.state = TradeSession.State.FINALIZING;
        try {
            if (!prepareAndCommit(s)) return; // aborted (items returned) inside
        } catch (RuntimeException e) {
            // Anything thrown before the commit rolled back with the transaction: nothing was exchanged.
            plugin.getLogger().log(Level.SEVERE, "Trade between " + s.a + " and " + s.b + " failed before completion; returning items", e);
            abort(s, "Something went wrong, so nothing was exchanged.");
            return;
        }
        // Committed: money has moved and the escrow rows now hold what each side is owed.
        Player pa = Bukkit.getPlayer(s.a);
        Player pb = Bukkit.getPlayer(s.b);
        List<ItemStack> fromA = TradeSession.items(s.offerA);
        List<ItemStack> fromB = TradeSession.items(s.offerB);
        long ma = s.moneyA;
        long mb = s.moneyB;
        String logA = Inventories.summarise(fromA);
        String logB = Inventories.summarise(fromB);
        long now = Instant.now().getEpochSecond();
        db.async(() -> db.update("INSERT INTO trade_log(created_at, a_uuid, b_uuid, a_items, b_items, a_money, b_money) VALUES (?,?,?,?,?,?,?)",
                now, s.a.toString(), s.b.toString(), logA, logB, ma, mb));
        boolean delivered = false;
        try {
            if (ma > 0 || mb > 0) economy.loadOnline(List.of(pa, pb)); // refresh cached balances
            Inventories.giveOrDrop(pb, fromA);
            Inventories.giveOrDrop(pa, fromB);
            delivered = true;
        } catch (RuntimeException e) {
            // Keep the escrow rows: the owed items are delivered on each player's next join.
            plugin.getLogger().log(Level.SEVERE, "Trade between " + s.a + " and " + s.b + " was committed but delivery failed; items stay in trade_escrow", e);
        }
        finish(s, delivered);
        if (delivered) {
            Msg.ok(pa, "Trade with " + pb.getName() + " complete.");
            Msg.ok(pb, "Trade with " + pa.getName() + " complete.");
        } else {
            Msg.err(pa, "The trade went through but delivery failed. Your items will be given to you when you next join.");
            Msg.err(pb, "The trade went through but delivery failed. Your items will be given to you when you next join.");
        }
    }

    /**
     * Everything up to and including the commit. Returns false after calling {@link #abort} when a check fails;
     * exceptions propagate (the transaction has rolled back by then).
     */
    private boolean prepareAndCommit(TradeSession s) {
        Player pa = Bukkit.getPlayer(s.a);
        Player pb = Bukkit.getPlayer(s.b);
        if (pa == null || pb == null) {
            abort(s, "The other player left.");
            return false;
        }
        if (tooFar(pa, pb)) {
            abort(s, "You are too far apart to complete the trade.");
            return false;
        }
        boolean money = s.moneyA > 0 || s.moneyB > 0;
        if (money && !config.economyEnabled()) {
            abort(s, "The economy was turned off, so money can't be traded.");
            return false;
        }
        List<ItemStack> fromA = TradeSession.items(s.offerA);
        List<ItemStack> fromB = TradeSession.items(s.offerB);
        // Nobody must end up with items they cannot carry: B receives A's items and vice versa.
        if (!Inventories.canFit(pb, fromA) || !Inventories.canFit(pa, fromB)) {
            abort(s, "Not enough inventory space for the items being received.");
            return false;
        }
        // Serialise first: if this throws, nothing has been touched yet.
        Map<String, String> owed = new LinkedHashMap<>();
        owed.put(s.a.toString(), fromB.isEmpty() ? null : Inventories.encode(fromB)); // a is owed what b offered
        owed.put(s.b.toString(), fromA.isEmpty() ? null : Inventories.encode(fromA));
        // Both inventories already lack the offered items; make that durable before the rows are rewritten, otherwise a crash
        // could restore an old inventory that still has the offered item and then also deliver what is owed.
        pa.saveData();
        pb.saveData();
        long now = Instant.now().getEpochSecond();
        EconomyStore.Result result = economy.store().swap(s.a, s.b, s.moneyA, s.moneyB, "Trade",
                () -> escrow.replaceInTransaction(now, owed));
        if (!result.ok()) {
            abort(s, result.status() == EconomyStore.Status.RECEIVER_FULL
                    ? "One of you can't hold that much money." : "Someone no longer has the money they offered.");
            return false;
        }
        return true;
    }

    private void abort(TradeSession s, String reason) {
        s.state = TradeSession.State.OPEN; // allow cancel() to run
        cancel(s, reason);
    }

    /** Cancels the trade and returns every offered item to its owner. */
    private void cancel(TradeSession s, String reason) {
        if (s.state == TradeSession.State.DONE) return;
        if (s.countdownTask != null) {
            s.countdownTask.cancel();
            s.countdownTask = null;
        }
        for (UUID uuid : List.of(s.a, s.b)) {
            Player p = Bukkit.getPlayer(uuid);
            List<ItemStack> mine = TradeSession.items(s.offerOf(uuid));
            if (p != null) {
                Arrays.fill(s.offerOf(uuid), null); // handed out exactly once, even if cancel() were ever re-entered
                Inventories.giveOrDrop(p, mine);
                Msg.err(p, "Trade cancelled: " + reason);
            }
            // An offline owner's items stay in trade_escrow and are returned on next join.
        }
        finish(s, true);
    }

    private void finish(TradeSession s, boolean clearRows) {
        s.state = TradeSession.State.DONE;
        for (UUID uuid : List.of(s.a, s.b)) {
            sessions.remove(uuid);
            View view = views.remove(uuid);
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue; // offline: the escrow row stays and is delivered on next join
            // Never close the window of a player whose close event we are inside of.
            if (view != null && !uuid.equals(closing) && p.getOpenInventory().getTopInventory().getHolder() == view) p.closeInventory();
            if (!clearRows) continue;
            // The items are back in the inventory: save the player, and only then delete the row (a crash in between
            // delivers the row again rather than losing the items).
            if (!p.isDead()) p.saveData();
            clearEscrow(uuid);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof View view)) return;
        TradeSession s = view.session;
        if (s.state == TradeSession.State.FINALIZING || s.state == TradeSession.State.DONE) return;
        if (event.getPlayer() instanceof Player p) {
            // The cursor item belongs to the player already; only the session's items need returning.
            cancelFor(s, p, p.getName() + " closed the trade window.");
        }
    }

    /** Cancels while {@code p} is mid-event (close, quit, death): their window is left to the server to close. */
    private void cancelFor(TradeSession s, Player p, String reason) {
        UUID before = closing;
        closing = p.getUniqueId();
        try {
            cancel(s, reason);
        } finally {
            closing = before;
        }
    }

    /**
     * Dying mid-trade: the offered items drop with the rest of the inventory (or stay in it under keepInventory), exactly
     * as if they had never been moved. Without this they would be given to a dead player and lost.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent event) {
        Player p = event.getEntity();
        UUID uuid = p.getUniqueId();
        TradeSession s = sessions.get(uuid);
        if (s == null) return;
        ItemStack[] offer = s.offerOf(uuid);
        List<ItemStack> mine = TradeSession.items(offer);
        Arrays.fill(offer, null);
        if (event.getKeepInventory()) Inventories.giveOrDrop(p, mine);
        else event.getDrops().addAll(mine);
        cancelFor(s, p, p.getName() + " died.");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player quitter = event.getPlayer();
        UUID uuid = quitter.getUniqueId();
        TradeSession s = sessions.get(uuid);
        // cancel() gives the quitter their items back while they are still online, so they are saved with the player.
        if (s != null) cancelFor(s, quitter, quitter.getName() + " left the game.");
        Invite sent = invitesBySender.remove(uuid);
        if (sent != null) sent.expiry().cancel();
        invitesBySender.values().removeIf(i -> {
            if (!i.to().equals(uuid)) return false;
            i.expiry().cancel();
            return true;
        });
    }

    /** Items owed from an interrupted or half-delivered trade are handed over when the owner next joins. */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        String uid = uuid.toString();
        db.async(() -> {
            String data = escrow.get(uid);
            if (data == null) return;
            List<ItemStack> items;
            try {
                items = Inventories.decode(data);
            } catch (IllegalStateException e) {
                plugin.getLogger().warning("Could not restore escrowed trade items for " + uid + ": " + e.getMessage());
                return; // keep the row so an admin can recover it
            }
            Bukkit.getScheduler().runTask(plugin, () -> {
                Player p = Bukkit.getPlayer(uuid);
                if (p == null || sessions.containsKey(uuid)) return; // in a live trade again: leave the row for later
                Inventories.giveOrDrop(p, items);
                p.saveData(); // on disk before the row goes
                Msg.info(p, "Items from a trade that was interrupted were given to you.");
                db.async(() -> escrow.delete(uid));
            });
        });
    }

    /** Server stop: return everything, close windows. */
    public void shutdown() {
        shutdown("the server is stopping.");
    }

    /** Cancels every open trade (items go back) and drops pending invites. {@code reason} is shown to the traders. */
    public void shutdown(String reason) {
        for (TradeSession s : new ArrayList<>(new java.util.HashSet<>(sessions.values()))) {
            cancel(s, reason);
        }
        for (Invite i : invitesBySender.values()) i.expiry().cancel();
        invitesBySender.clear();
    }
}
