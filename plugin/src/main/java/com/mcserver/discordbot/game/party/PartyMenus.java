package com.mcserver.discordbot.game.party;

import com.mcserver.discordbot.game.group.GroupMenus;
import com.mcserver.discordbot.game.group.Privacy;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.party.PartyBook.Party;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The click menu of /party. */
final class PartyMenus {

    private final PartiesModule parties;
    private final SettingsService settings;
    private final Privacy privacy;

    PartyMenus(PartiesModule parties, SettingsService settings, Privacy privacy) {
        this.parties = parties;
        this.settings = settings;
        this.privacy = privacy;
    }

    void open(Player p) {
        MenuManager.open(p, this::page);
    }

    private MenuManager.Menu page(Player p) {
        Party party = parties.of(p.getUniqueId());
        return party == null ? none(p) : members(p, party);
    }

    private void privacy(MenuManager.Menu m, Player p) {
        GroupMenus.foot(m, 4, Items.make(Material.COMPARATOR, "§bWho may reach you"), () -> MenuManager.push(p, GroupMenus.privacy(privacy, Privacy.Choice.PARTY_INVITES)));
    }

    private MenuManager.Menu none(Player p) {
        MenuManager.Menu m = new MenuManager.Menu("Party", 3);
        m.set(4, Items.make(Material.CAKE, "§dStart a party", "§7Invite someone and play together"), e -> GroupMenus.run(p, "party create"));
        int slot = 9;
        for (Party in : parties.invitations(p.getUniqueId())) {
            if (slot == 18) break;
            String leader = in.members().get(in.leader());
            m.set(slot++, Items.make(Material.LIME_DYE, "§aParty of " + leader, "§7" + in.members().size() + " members", "§eClick to join", "§eRight click to decline"),
                    e -> GroupMenus.run(p, "party " + (e.isRightClick() ? "deny " : "join ") + leader));
        }
        privacy(m, p);
        return m;
    }

    private MenuManager.Menu members(Player p, Party party) {
        boolean leads = party.leads(p.getUniqueId());
        int size = party.members().size();
        MenuManager.Menu m = new MenuManager.Menu("Your party", Math.min(6, 2 + (size - 1) / 9));
        int slot = 0;
        for (Map.Entry<UUID, String> e : party.members().entrySet()) {
            if (slot >= m.bottomRow()) break;
            UUID u = e.getKey();
            boolean on = Bukkit.getPlayer(u) != null;
            m.set(slot++, GroupMenus.head(u, (party.leads(u) ? "§6" : on ? "§a" : "§7") + e.getValue(), List.of(party.leads(u) ? "§6Leader" : "§7Member", on ? "§aOnline" : "§7Offline")),
                    u.equals(p.getUniqueId()) ? null : c -> MenuManager.push(p, member(party, u, e.getValue())));
        }
        if (leads) GroupMenus.foot(m, 0, Items.make(Material.EMERALD, "§aInvite someone"), () -> GroupMenus.ask(p, "Who do you want in your party?", "/party invite "));
        if (settings.getBoolean("parties.chat")) GroupMenus.foot(m, 1, Items.make(Material.PAPER, "§eParty chat on or off"), () -> GroupMenus.leave(p, "party chat"));
        if (settings.getBoolean("parties.teleport")) {
            GroupMenus.foot(m, 2, leads ? Items.make(Material.BELL, "§bCall everyone over") : Items.make(Material.ENDER_PEARL, "§bGo to the leader", "§7When they called the party over"),
                    () -> GroupMenus.leave(p, leads ? "party summon" : "party come"));
        }
        GroupMenus.foot(m, 3, Items.make(Material.OAK_DOOR, "§cLeave" + (leads ? " or disband" : "")), () -> MenuManager.push(p, leads ? goodbye()
                : GroupMenus.confirm("Leave the party", "You leave the party.", q -> bye(q, "party leave"))));
        privacy(m, p);
        return m;
    }

    private void bye(Player p, String command) {
        p.chat("/minecord:" + command);
        open(p);
    }

    private MenuManager.Page goodbye() {
        return p -> {
            MenuManager.Menu m = new MenuManager.Menu("Leave or disband", 3);
            m.set(11, Items.make(Material.OAK_DOOR, "§eLeave", "§7Someone else leads the party"), e -> bye(p, "party leave"));
            m.set(15, Items.make(Material.TNT, "§cDisband", "§7Ends the party for everyone"), e -> bye(p, "party disband"));
            return m;
        };
    }

    private MenuManager.Page member(Party party, UUID u, String name) {
        return p -> {
            if (parties.of(u) != party || parties.of(p.getUniqueId()) != party) return page(p);
            MenuManager.Menu m = new MenuManager.Menu(name, 3);
            boolean on = Bukkit.getPlayer(u) != null;
            m.set(4, GroupMenus.head(u, (on ? "§a" : "§7") + name, List.of(on ? "§aOnline" : "§7Offline")), null);
            if (on && settings.getBoolean("parties.teleport")) m.set(11, Items.make(Material.ENDER_PEARL, "§bTeleport to them"), e -> GroupMenus.leave(p, "party tp " + name));
            if (party.leads(p.getUniqueId())) {
                m.set(13, Items.make(Material.GOLDEN_HELMET, "§6Make them the leader"), e -> MenuManager.push(p,
                        GroupMenus.confirm("New leader", name + " will lead the party.", q -> bye(q, "party leader " + name))));
                m.set(15, Items.make(Material.BARRIER, "§cRemove from the party"), e -> MenuManager.push(p,
                        GroupMenus.confirm("Remove from the party", name + " has to leave the party.", q -> bye(q, "party kick " + name))));
            }
            return m;
        };
    }
}
