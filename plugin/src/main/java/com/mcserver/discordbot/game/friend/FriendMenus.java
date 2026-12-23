package com.mcserver.discordbot.game.friend;

import com.mcserver.discordbot.game.group.GroupMenus;
import com.mcserver.discordbot.game.group.Privacy;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** The click menu of /friend. */
final class FriendMenus {

    private final FriendsModule friends;
    private final SettingsService settings;
    private final Privacy privacy;

    FriendMenus(FriendsModule friends, SettingsService settings, Privacy privacy) {
        this.friends = friends;
        this.settings = settings;
        this.privacy = privacy;
    }

    /** The friend when they are online as far as this player may know, else null. */
    private Player online(Player p, UUID friend) {
        Player f = Bukkit.getPlayer(friend);
        return f != null && friends.seen(p, f) ? f : null;
    }

    void open(Player p) {
        MenuManager.open(p, MenuManager.paged("Friends", () -> {
            FriendBook book = friends.book();
            List<UUID> all = book.of(p.getUniqueId());
            all.sort(Comparator.comparing((UUID u) -> online(p, u) == null).thenComparing(u -> book.name(u).toLowerCase(Locale.ROOT)));
            List<MenuManager.Entry> out = new ArrayList<>();
            for (UUID u : all) {
                boolean on = online(p, u) != null;
                String name = (on ? "§a" : "§7") + book.name(u);
                List<String> lore = List.of(on ? "§aOnline" : "§7Offline", "§eClick for more");
                out.add(new MenuManager.Entry(on ? GroupMenus.head(u, name, lore) : Items.make(Material.SKELETON_SKULL, 1, name, lore), e -> MenuManager.push(p, friend(u))));
            }
            return out;
        }, m -> {
            int open = friends.book().requestsTo(p.getUniqueId()).size();
            GroupMenus.foot(m, 0, Items.make(Material.EMERALD, "§aAdd a friend"), () -> GroupMenus.ask(p, "Who do you want as a friend?", "/friend add "));
            GroupMenus.foot(m, 1, Items.make(open > 0 ? Material.WRITABLE_BOOK : Material.BOOK, "§eFriend requests: " + open), () -> MenuManager.push(p, requests(p)));
            GroupMenus.foot(m, 4, Items.make(Material.COMPARATOR, "§bWho may reach you"), () -> MenuManager.push(p,
                    GroupMenus.privacy(privacy, Privacy.Choice.FRIEND_REQUESTS, Privacy.Choice.FRIEND_ONLINE, Privacy.Choice.FRIEND_TELEPORT)));
        }));
    }

    private MenuManager.Page friend(UUID u) {
        return p -> {
            String name = friends.book().name(u);
            if (!friends.areFriends(p.getUniqueId(), u)) return null;
            MenuManager.Menu m = new MenuManager.Menu(name, 3);
            boolean on = online(p, u) != null;
            m.set(4, on ? GroupMenus.head(u, "§a" + name, List.of("§aOnline")) : Items.make(Material.SKELETON_SKULL, "§7" + name, "§7Offline"), null);
            if (on && settings.getBoolean("friends.teleport")) m.set(11, Items.make(Material.ENDER_PEARL, "§bTeleport to them"), e -> GroupMenus.leave(p, "friend tp " + name));
            if (on && settings.isModuleEnabled("parties")) m.set(13, Items.make(Material.CAKE, "§dInvite to your party"), e -> GroupMenus.leave(p, "party invite " + name));
            m.set(15, Items.make(Material.BARRIER, "§cRemove friend"), e -> MenuManager.push(p,
                    GroupMenus.confirm("Remove friend", name + " will no longer be your friend.", q -> {
                        q.chat("/minecord:friend remove " + name);
                        open(q);
                    })));
            return m;
        };
    }

    private MenuManager.Page requests(Player p) {
        return MenuManager.paged("Friend requests", () -> {
            FriendBook book = friends.book();
            List<MenuManager.Entry> out = new ArrayList<>();
            for (UUID u : book.requestsTo(p.getUniqueId())) {
                String name = book.name(u);
                out.add(new MenuManager.Entry(Items.make(Material.LIME_DYE, "§a" + name, "§7Wants to be your friend", "§eClick to accept", "§eRight click to decline"),
                        e -> GroupMenus.run(p, "friend " + (e.isRightClick() ? "deny " : "accept ") + name)));
            }
            for (UUID u : book.requestsFrom(p.getUniqueId())) {
                String name = book.name(u);
                out.add(new MenuManager.Entry(Items.make(Material.CLOCK, "§7" + name, "§7Has not answered yet", "§eShift-click to take it back"), e -> {
                    if (e.isShiftClick()) GroupMenus.run(p, "friend remove " + name);
                }));
            }
            return out;
        });
    }
}
