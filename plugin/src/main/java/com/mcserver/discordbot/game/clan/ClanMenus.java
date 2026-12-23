package com.mcserver.discordbot.game.clan;

import com.mcserver.discordbot.game.clan.ClanBook.Clan;
import com.mcserver.discordbot.game.clan.ClanBook.Flag;
import com.mcserver.discordbot.game.clan.ClanBook.Member;
import com.mcserver.discordbot.game.clan.ClanBook.Role;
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

/** The click menu of /clan. */
final class ClanMenus {

    private static final int[] AMOUNTS = {10, 100, 1000};

    private final ClansModule clans;
    private final SettingsService settings;
    private final Privacy privacy;

    ClanMenus(ClansModule clans, SettingsService settings, Privacy privacy) {
        this.clans = clans;
        this.settings = settings;
        this.privacy = privacy;
    }

    void open(Player p) {
        MenuManager.open(p, this::page);
    }

    private MenuManager.Menu page(Player p) {
        Clan c = clans.clanOf(p.getUniqueId());
        return c == null ? none(p) : home(p, c, c.member(p.getUniqueId()).role());
    }

    private void bye(Player p, String command) {
        p.chat("/minecord:" + command);
        open(p);
    }

    private static boolean online(Player p, UUID u) {
        Player on = Bukkit.getPlayer(u);
        return on != null && p.canSee(on);
    }

    private MenuManager.Menu none(Player p) {
        MenuManager.Menu m = new MenuManager.Menu("Clan", 3);
        m.set(3, Items.make(Material.WHITE_BANNER, "§aStart a clan"), e -> GroupMenus.ask(p, "What is your clan called?", "/clan create "));
        m.set(5, Items.make(Material.BOOKSHELF, "§bAll clans"), e -> MenuManager.push(p, all(p)));
        int slot = 9;
        for (Clan c : clans.invitations(p.getUniqueId())) {
            if (slot == 18) break;
            m.set(slot++, Items.make(Material.LIME_DYE, "§a" + c.name, "§7Invites you", "§eClick to join", "§eRight click to decline"), e -> GroupMenus.run(p, "clan " + (e.isRightClick() ? "deny " : "join ") + c.name));
        }
        GroupMenus.foot(m, 4, Items.make(Material.COMPARATOR, "§bWho may reach you"), () -> MenuManager.push(p, GroupMenus.privacy(privacy, Privacy.Choice.CLAN_INVITES)));
        return m;
    }

    private MenuManager.Page all(Player p) {
        return MenuManager.paged("All clans", () -> {
            List<MenuManager.Entry> out = new ArrayList<>();
            boolean free = clans.clanOf(p.getUniqueId()) == null;
            for (Clan c : clans.book().ranked(ClanBook.Sort.LEVEL)) {
                List<String> lore = new ArrayList<>();
                if (!c.description.isEmpty()) lore.add("§f" + c.description);
                if (settings.getBoolean("clans.levels")) lore.add("§7Level " + clans.level(c) + ", " + c.kills + " kills");
                lore.add("§7Members: " + c.members().size() + " of " + clans.room(c));
                if (c.is(Flag.OPEN)) lore.add(free ? "§eClick to join" : "§7Anyone can join");
                out.add(new MenuManager.Entry(Items.make(c.is(Flag.OPEN) ? Material.LIME_BANNER : Material.WHITE_BANNER, 1, "§3[" + c.tag + "] §f" + c.name, lore), !free || !c.is(Flag.OPEN) ? null
                        : e -> MenuManager.push(p, GroupMenus.confirm("Join " + c.name, "You join this clan.", q -> bye(q, "clan join " + c.name)))));
            }
            return out;
        });
    }

    private MenuManager.Menu home(Player p, Clan c, Role role) {
        MenuManager.Menu m = new MenuManager.Menu("[" + c.tag + "] " + c.name, 5);
        List<String> about = new ArrayList<>();
        if (!c.description.isEmpty()) about.add("§f" + c.description);
        if (settings.getBoolean("clans.levels")) about.add("§7Level " + clans.level(c) + ", " + c.kills + " kills");
        about.add("§7Members: " + c.members().size() + " of " + clans.room(c));
        m.set(4, Items.make(Material.WHITE_BANNER, 1, "§3[" + c.tag + "] §f" + c.name, about), null);
        m.set(19, Items.make(Material.PLAYER_HEAD, "§aMembers"), e -> MenuManager.push(p, members(p, c)));
        if (settings.getInt("clans.homes") > 0) m.set(20, Items.make(Material.RED_BED, "§bClan homes"), e -> MenuManager.push(p, homes(p, c)));
        if (settings.getBoolean("clans.bank") && settings.isModuleEnabled("economy")) m.set(21, Items.make(Material.GOLD_INGOT, "§6Clan bank: " + clans.money(c.bank)), e -> MenuManager.push(p, bank(c)));
        if (settings.getBoolean("clans.chat")) m.set(22, Items.make(Material.PAPER, "§eClan chat on or off"), e -> GroupMenus.leave(p, "clan chat"));
        m.set(23, Items.make(Material.BOOK, "§eWhat happened", "§7Shown in chat"), e -> GroupMenus.leave(p, "clan log"));
        m.set(24, Items.make(Material.BOOKSHELF, "§bAll clans"), e -> MenuManager.push(p, all(p)));
        m.set(25, Items.make(Material.COMPARATOR, "§bWho may reach you"), e -> MenuManager.push(p, GroupMenus.privacy(privacy, Privacy.Choice.CLAN_INVITES)));
        if (role.manages()) m.set(29, Items.make(Material.EMERALD, "§aInvite someone"), e -> GroupMenus.ask(p, "Who do you want in your clan?", "/clan invite "));
        if (role == Role.LEADER) {
            m.set(31, Items.make(Material.REDSTONE_TORCH, "§bClan settings"), e -> MenuManager.push(p, flags(c)));
            m.set(33, Items.make(Material.TNT, "§cDisband the clan"), e -> MenuManager.push(p, GroupMenus.confirm("Disband the clan", "This ends the clan for all its members.", q -> {
                MenuManager.close(q);
                clans.confirmed(q, "disband " + c.id);
                q.chat("/minecord:clan disband");
            })));
        } else {
            m.set(33, Items.make(Material.OAK_DOOR, "§cLeave the clan"), e -> MenuManager.push(p, GroupMenus.confirm("Leave the clan", "You leave the clan.", q -> bye(q, "clan leave"))));
        }
        return m;
    }

    /** False when the player left or lost this clan while the page was open. */
    private boolean in(Player p, Clan c) {
        return clans.clanOf(p.getUniqueId()) == c;
    }

    private static String role(Role r) {
        return r == Role.LEADER ? "§6Leader" : r == Role.OFFICER ? "§eOfficer" : "§7Member";
    }

    private MenuManager.Page members(Player p, Clan c) {
        return MenuManager.paged("Members", () -> {
            List<Member> all = new ArrayList<>(in(p, c) ? c.members() : List.of());
            all.sort(Comparator.comparing(Member::role).reversed().thenComparing(m -> m.name().toLowerCase(Locale.ROOT)));
            List<MenuManager.Entry> out = new ArrayList<>();
            for (Member m : all) {
                boolean on = online(p, m.uuid());
                String name = (on ? "§a" : "§7") + m.name();
                List<String> lore = List.of(role(m.role()), on ? "§aOnline" : "§7Offline");
                Member me = c.member(p.getUniqueId());
                boolean below = me != null && me.role().manages() && m.role().compareTo(me.role()) < 0;
                out.add(new MenuManager.Entry(on ? GroupMenus.head(m.uuid(), name, lore) : Items.make(Material.SKELETON_SKULL, 1, name, lore), below ? e -> MenuManager.push(p, member(c, m.uuid())) : null));
            }
            return out;
        });
    }

    private MenuManager.Page member(Clan c, UUID u) {
        return p -> {
            Member them = in(p, c) ? c.member(u) : null;
            if (them == null) return page(p);
            MenuManager.Menu m = new MenuManager.Menu(them.name(), 3);
            String name = them.name();
            boolean officer = them.role() == Role.OFFICER;
            m.set(4, Items.make(Material.PLAYER_HEAD, "§f" + name, role(them.role())), null);
            if (c.member(p.getUniqueId()).role() == Role.LEADER) {
                m.set(11, Items.make(officer ? Material.LEATHER_HELMET : Material.IRON_HELMET, officer ? "§eMake them a member" : "§eMake them an officer"), e -> GroupMenus.run(p, "clan " + (officer ? "demote " : "promote ") + name));
                m.set(13, Items.make(Material.GOLDEN_HELMET, "§6Make them the leader"), e -> MenuManager.push(p,
                        GroupMenus.confirm("New leader", name + " will lead the clan and you become an officer.", q -> {
                            clans.confirmed(q, "leader " + u);
                            bye(q, "clan leader " + name);
                        })));
            }
            m.set(15, Items.make(Material.BARRIER, "§cKick from the clan"), e -> MenuManager.push(p, GroupMenus.confirm("Kick from the clan", name + " has to leave the clan.", q -> bye(q, "clan kick " + name))));
            return m;
        };
    }

    private MenuManager.Page homes(Player p, Clan c) {
        return MenuManager.paged("Clan homes", () -> {
            List<MenuManager.Entry> out = new ArrayList<>();
            if (!in(p, c)) return out;
            boolean manages = c.member(p.getUniqueId()).role().manages();
            for (String home : c.homes.keySet()) {
                List<String> lore = manages ? List.of("§eClick to teleport", "§eShift-click to remove it") : List.of("§eClick to teleport");
                out.add(new MenuManager.Entry(Items.make(Material.RED_BED, 1, "§b" + home, lore), e -> {
                    if (!e.isShiftClick()) GroupMenus.leave(p, "clan home " + home);
                    else if (manages) MenuManager.push(p, GroupMenus.confirm("Remove clan home", "This removes the clan home " + home + ".", q -> bye(q, "clan delhome " + home)));
                }));
            }
            return out;
        }, m -> {
            if (in(p, c) && c.member(p.getUniqueId()).role().manages()) {
                GroupMenus.foot(m, 0, Items.make(Material.EMERALD, "§aNew home where you stand"), () -> GroupMenus.ask(p, "What is this clan home called?", "/clan sethome "));
            }
        });
    }

    private MenuManager.Page bank(Clan c) {
        return p -> {
            if (!in(p, c)) return page(p);
            MenuManager.Menu m = new MenuManager.Menu("Clan bank", 4);
            m.set(4, Items.make(Material.GOLD_BLOCK, "§6" + clans.money(c.bank)), null);
            boolean out = ClansModule.mayWithdraw(c, c.member(p.getUniqueId()).role());
            for (int i = 0; i < AMOUNTS.length; i++) {
                int amount = AMOUNTS[i];
                m.set(10 + i, Items.make(Material.LIME_DYE, "§aPut in " + clans.money(amount * 100L)), e -> GroupMenus.run(p, "clan deposit " + amount));
                if (out) m.set(19 + i, Items.make(Material.ORANGE_DYE, "§6Take out " + clans.money(amount * 100L)), e -> GroupMenus.run(p, "clan withdraw " + amount));
            }
            m.set(14, Items.make(Material.NAME_TAG, "§aPut in another amount"), e -> GroupMenus.ask(p, "How much do you put in?", "/clan deposit "));
            if (out) m.set(23, Items.make(Material.NAME_TAG, "§6Take out another amount"), e -> GroupMenus.ask(p, "How much do you take out?", "/clan withdraw "));
            return m;
        };
    }

    private MenuManager.Page flags(Clan c) {
        return p -> {
            if (!in(p, c)) return page(p);
            MenuManager.Menu m = new MenuManager.Menu("Clan settings", 3);
            for (int i = 0; i < Flag.values().length; i++) {
                Flag f = Flag.values()[i];
                boolean on = c.is(f);
                m.set(10 + i, Items.make(on ? Material.LIME_DYE : Material.GRAY_DYE, "§b" + f.meaning(), on ? "§aOn" : "§7Off", "§eClick to change"), e -> GroupMenus.run(p, "clan set " + f.key() + (on ? " off" : " on")));
            }
            m.set(15, Items.make(Material.NAME_TAG, "§bChange the tag"), e -> GroupMenus.ask(p, "What is the new tag?", "/clan tag "));
            m.set(16, Items.make(Material.WRITABLE_BOOK, "§bChange the description"), e -> GroupMenus.ask(p, "What should others read about your clan?", "/clan describe "));
            return m;
        };
    }
}
