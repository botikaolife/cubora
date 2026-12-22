package com.mcserver.discordbot.game.group;

import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * What the menus of /friend, /party and /clan share. A button types the command for the player, so permissions, world
 * rules and every check are those of the command and a menu can never do more than chat can. Main thread.
 */
public final class GroupMenus {

    /** Bottom row, counted from its first slot: the places the menu framework leaves free. */
    public static final int[] FOOT = {1, 2, 5, 6, 7};

    private GroupMenus() { }

    /** Runs a command as if typed and draws the page again once it had time to work. */
    public static void run(Player p, String command) {
        p.chat("/minecord:" + command);
        Bukkit.getScheduler().runTaskLater(JavaPlugin.getProvidingPlugin(GroupMenus.class), () -> {
            if (p.isOnline() && MenuManager.isOpen(p)) MenuManager.refresh(p);
        }, 4);
    }

    /** Runs a command and closes the menu, for what happens in chat or somewhere else. */
    public static void leave(Player p, String command) {
        MenuManager.close(p);
        p.chat("/minecord:" + command);
    }

    /** Closes the menu and lets the player finish a command in chat. */
    public static void ask(Player p, String text, String command) {
        MenuManager.close(p);
        Clickable.finish(p, text, command);
    }

    /** A player's head; with their face only while they are online, because looking up others asks Mojang. */
    public static ItemStack head(UUID who, String name, List<String> lore) {
        ItemStack item = Items.make(Material.PLAYER_HEAD, 1, name, lore);
        OfflinePlayer online = Bukkit.getPlayer(who);
        if (online != null) item.editMeta(SkullMeta.class, m -> m.setOwningPlayer(online));
        return item;
    }

    public static void foot(MenuManager.Menu m, int place, ItemStack item, Runnable click) {
        m.set(m.bottomRow() + FOOT[place], item, e -> click.run());
    }

    /** "Are you sure?" The page before comes back unless {@code yes} closes the menu. */
    public static MenuManager.Page confirm(String title, String what, Consumer<Player> yes) {
        return p -> {
            MenuManager.Menu m = new MenuManager.Menu(title, 3);
            m.set(11, Items.make(Material.LIME_WOOL, "§aYes", "§7" + what), e -> yes.accept(p));
            m.set(15, Items.make(Material.RED_WOOL, "§cNo, go back"), e -> MenuManager.back(p));
            return m;
        };
    }

    /** Each choice with its value; a click goes to the next one. */
    public static MenuManager.Page privacy(Privacy privacy, Privacy.Choice... choices) {
        return p -> {
            MenuManager.Menu m = new MenuManager.Menu("Who may reach you", 3);
            for (int i = 0; i < choices.length; i++) {
                Privacy.Choice c = choices[i];
                String now = privacy.get(p.getUniqueId(), c);
                m.set(choices.length == 1 ? 13 : 11 + 2 * i, Items.make(now.equals("off") || now.equals("nobody") ? Material.RED_DYE : now.equals(c.options().get(0)) ? Material.LIME_DYE : Material.YELLOW_DYE,
                        "§b" + c.meaning(), "§7Now: §f" + now, "§eClick to change"), e -> {
                    List<String> all = c.options();
                    privacy.set(p.getUniqueId(), c, all.get((all.indexOf(privacy.get(p.getUniqueId(), c)) + 1) % all.size()));
                    MenuManager.refresh(p);
                });
            }
            return m;
        };
    }
}
