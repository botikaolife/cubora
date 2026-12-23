package com.mcserver.discordbot.game.gui;

import com.mcserver.discordbot.game.util.Msg;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Click-menu framework used by homes, warps, kits and every later menu (/help, /settings, /setup).
 *
 * <ul>
 *   <li>Items in a {@link Menu} can never be taken out; each slot may carry a click handler.</li>
 *   <li>A {@link Page} renders a menu on demand. {@link #open} starts a fresh chain, {@link #push} opens a
 *       child page, and the bottom row of every menu gets a <b>Back</b> button (when there is a page to go
 *       back to) and a <b>Close</b> button unless the page already used those slots.</li>
 *   <li>{@link #paged} builds a page of up to 45 entries with previous/next arrows.</li>
 *   <li>The chain is forgotten when the menu is closed, the player quits, or {@link #closeAll} runs.</li>
 * </ul>
 * All methods must be called on the main server thread. Trading has its own, stricter inventory handling.
 */
public final class MenuManager implements Listener {

    /** Slots in the bottom row, counted from its first slot. */
    private static final int COL_PREVIOUS = 0;
    private static final int COL_BACK = 3;
    private static final int COL_CLOSE = 4;
    private static final int COL_NEXT = 8;

    private static final Map<UUID, NavStack<Page>> STACKS = new HashMap<>();
    /** Who the menu being built is for, so its texts can be in their language. Main thread. */
    private static Player viewer;

    /** The text as the reader of the menu being built should see it. */
    static String tr(String text) {
        return Msg.tr(viewer, text);
    }

    /** Builds the menu for one screen. Called again on every {@link #refresh}, so keep state in the page. */
    @FunctionalInterface
    public interface Page {
        /** The menu to show, or null to close the player's menu instead. */
        Menu render(Player player);
    }

    public static final class Menu implements InventoryHolder {
        private final Inventory inventory;
        private final int rows;
        private final Map<Integer, Consumer<InventoryClickEvent>> handlers = new HashMap<>();

        public Menu(String title, int rows) {
            this.rows = Math.max(1, Math.min(6, rows));
            this.inventory = Bukkit.createInventory(this, this.rows * 9, Component.text(tr(title)));
        }

        public void set(int slot, ItemStack item, Consumer<InventoryClickEvent> onClick) {
            if (slot < 0 || slot >= inventory.getSize()) return;
            inventory.setItem(slot, item);
            if (onClick != null) handlers.put(slot, onClick);
            else handlers.remove(slot);
        }

        public int rows() {
            return rows;
        }

        /** First slot of the bottom row, where navigation buttons go. */
        public int bottomRow() {
            return (rows - 1) * 9;
        }

        boolean isFree(int slot) {
            ItemStack item = inventory.getItem(slot);
            return item == null || item.getType() == Material.AIR;
        }

        /** Opens this menu without touching the navigation chain. Prefer {@link MenuManager#open}. */
        public void open(Player player) {
            player.openInventory(inventory);
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    /** One entry of a paged menu. */
    public record Entry(ItemStack item, Consumer<InventoryClickEvent> onClick) { }

    /** A 6-row page showing {@value Paging#PER_PAGE} entries with previous/next arrows. */
    public static Page paged(String title, List<Entry> entries) {
        return new PagedPage(title, () -> entries, 0, null);
    }

    /**
     * Like {@link #paged(String, List)}, but the entries are built again every time the page is drawn, so a click
     * that changes data (a switch, a number) shows its new state after {@link #refresh}.
     */
    public static Page paged(String title, Supplier<List<Entry>> entries) {
        return new PagedPage(title, entries, 0, null);
    }

    /** With buttons of its own in the bottom row; columns 1, 2, 5, 6 and 7 are free there. */
    public static Page paged(String title, Supplier<List<Entry>> entries, Consumer<Menu> footer) {
        return new PagedPage(title, entries, 0, footer);
    }

    private static final class PagedPage implements Page {
        private final String title;
        private final Supplier<List<Entry>> source;
        private final Consumer<Menu> footer;
        private int page;

        PagedPage(String title, Supplier<List<Entry>> source, int page, Consumer<Menu> footer) {
            this.footer = footer;
            this.title = title;
            this.source = source;
            this.page = page;
        }

        @Override
        public Menu render(Player player) {
            List<Entry> entries = source.get();
            int pages = Paging.pageCount(entries.size(), Paging.PER_PAGE);
            page = Paging.clamp(page, pages);
            Menu menu = new Menu(title + (pages > 1 ? " (" + (page + 1) + "/" + pages + ")" : ""), 6);
            int start = Paging.start(page, Paging.PER_PAGE);
            for (int i = 0; i < Paging.PER_PAGE && start + i < entries.size(); i++) {
                Entry entry = entries.get(start + i);
                menu.set(i, entry.item(), entry.onClick());
            }
            int bottom = menu.bottomRow();
            if (page > 0) {
                menu.set(bottom + COL_PREVIOUS, Items.make(Material.ARROW, "§ePrevious page"), e -> { page--; refresh(player); });
            }
            if (page < pages - 1) {
                menu.set(bottom + COL_NEXT, Items.make(Material.ARROW, "§eNext page"), e -> { page++; refresh(player); });
            }
            if (footer != null) footer.accept(menu);
            return menu;
        }
    }

    // ---- navigation ----------------------------------------------------------------------------------

    /** Starts a new chain with {@code page} as its root, replacing any chain the player had. */
    public static void open(Player player, Page page) {
        NavStack<Page> stack = new NavStack<>();
        stack.reset(page);
        STACKS.put(player.getUniqueId(), stack);
        show(player, page, stack);
    }

    /**
     * Opens {@code page} on top of the one being shown, so Back returns to it. If the player has no menu open
     * it behaves like {@link #open}.
     */
    public static void push(Player player, Page page) {
        NavStack<Page> stack = STACKS.get(player.getUniqueId());
        if (stack == null || stack.isEmpty() || !(player.getOpenInventory().getTopInventory().getHolder() instanceof Menu)) {
            open(player, page);
            return;
        }
        stack.push(page);
        show(player, page, stack);
    }

    /** Re-renders the page being shown (after its data changed). Does nothing when no chain exists. */
    public static void refresh(Player player) {
        NavStack<Page> stack = STACKS.get(player.getUniqueId());
        if (stack == null || stack.current() == null) return;
        show(player, stack.current(), stack);
    }

    /** Goes back one page; closes the menu when already at the root. */
    public static void back(Player player) {
        NavStack<Page> stack = STACKS.get(player.getUniqueId());
        Page previous = stack == null ? null : stack.back();
        if (previous == null) {
            close(player);
            return;
        }
        show(player, previous, stack);
    }

    /** Closes the player's menu and forgets the chain. */
    public static void close(Player player) {
        STACKS.remove(player.getUniqueId());
        if (player.getOpenInventory().getTopInventory().getHolder() instanceof Menu) player.closeInventory();
    }

    /** Closes every open menu (module switched off, plugin disabled). */
    public static void closeAll() {
        for (Player online : Bukkit.getOnlinePlayers()) close(online);
        STACKS.clear();
    }

    /** True when the player is looking at one of our menus. */
    public static boolean isOpen(Player player) {
        return player.getOpenInventory().getTopInventory().getHolder() instanceof Menu;
    }

    /** Old entry point kept for callers that just want a paged list. */
    public static void openPaged(Player player, String title, List<Entry> entries, int page) {
        open(player, new PagedPage(title, () -> entries, page, null));
    }

    private static void show(Player player, Page page, NavStack<Page> stack) {
        Menu menu;
        try {
            viewer = player;
            menu = page.render(player);
            if (menu != null) decorate(menu, player, stack);
        } catch (RuntimeException e) {
            STACKS.remove(player.getUniqueId());
            player.closeInventory();
            Msg.raw(player, "§cThat menu could not be opened. See the server log.");
            Bukkit.getLogger().warning("[Minecord] Menu render failed: " + e);
            return;
        } finally {
            viewer = null;
        }
        if (menu == null) {
            close(player);
            return;
        }
        menu.open(player);
    }

    /** Fills the bottom row with filler, then Back and Close where the page left those slots free. */
    private static void decorate(Menu menu, Player player, NavStack<Page> stack) {
        int bottom = menu.bottomRow();
        for (int col = 0; col < 9; col++) {
            if (menu.isFree(bottom + col)) menu.set(bottom + col, Items.filler(), null);
        }
        if (stack.canGoBack() && isFiller(menu, bottom + COL_BACK)) {
            menu.set(bottom + COL_BACK, Items.make(Material.SPECTRAL_ARROW, "§eBack"), e -> back(player));
        }
        if (isFiller(menu, bottom + COL_CLOSE)) {
            menu.set(bottom + COL_CLOSE, Items.make(Material.BARRIER, "§cClose"), e -> close(player));
        }
    }

    private static boolean isFiller(Menu menu, int slot) {
        ItemStack item = menu.getInventory().getItem(slot);
        return item != null && item.getType() == Material.GRAY_STAINED_GLASS_PANE && !menu.handlers.containsKey(slot);
    }

    // ---- events --------------------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof Menu menu)) return;
        event.setCancelled(true); // nothing moves in or out of a menu, whichever inventory was clicked
        if (event.getClickedInventory() != top) return;
        Consumer<InventoryClickEvent> handler = menu.handlers.get(event.getSlot());
        if (handler != null) handler.accept(event);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Menu) event.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof Menu)) return;
        // OPEN_NEW fires when we swap one page for another; every other reason means the player is done.
        if (event.getReason() == InventoryCloseEvent.Reason.OPEN_NEW) return;
        STACKS.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        STACKS.remove(event.getPlayer().getUniqueId());
    }
}
