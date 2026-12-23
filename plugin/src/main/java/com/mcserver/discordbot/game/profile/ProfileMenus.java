package com.mcserver.discordbot.game.profile;

import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.LoreWrap;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.gui.MenuManager.Entry;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.ProfileService;
import com.mcserver.discordbot.settings.SettingException;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The {@code /profiles} screens: choose a profile, read every change it would make, then shift-click to apply exactly
 * what was shown. The permission is checked again on every click that does something.
 */
final class ProfileMenus {

    private static final int WRAP = 40;
    private static final Map<String, Material> ICONS = Map.ofEntries(
            Map.entry("friends", Material.CAKE), Map.entry("creator", Material.SPYGLASS), Map.entry("lifesteal", Material.REDSTONE),
            Map.entry("survival", Material.OAK_SAPLING), Map.entry("hardcore", Material.WITHER_SKELETON_SKULL), Map.entry("creative", Material.BRICKS),
            Map.entry("factions", Material.IRON_SWORD), Map.entry("skyblock", Material.GRASS_BLOCK), Map.entry("prison", Material.IRON_BARS),
            Map.entry("minigames", Material.SLIME_BALL), Map.entry("events", Material.FIREWORK_ROCKET), Map.entry("roleplay", Material.PLAYER_HEAD),
            Map.entry("vanilla", Material.DIRT), Map.entry("custom", Material.CRAFTING_TABLE));

    private final ProfileService profiles;
    private final ProfileCommand command;

    ProfileMenus(ProfileService profiles, ProfileCommand command) {
        this.profiles = profiles;
        this.command = command;
    }

    void open(Player player) {
        MenuManager.open(player, MenuManager.paged("Server profiles", () -> {
            List<Entry> out = new ArrayList<>();
            for (ProfileService.Listing l : profiles.list()) {
                List<String> lore = new ArrayList<>(LoreWrap.wrap("§7" + l.profile().description(), WRAP));
                lore.add(l.builtIn() ? "§8Built in" : "§8Version " + l.revision() + " by " + l.by());
                lore.add("§eClick: see what it would change");
                out.add(new Entry(Items.make(l.builtIn() ? ICONS.getOrDefault(l.profile().id(), Material.BOOK) : Material.WRITABLE_BOOK, 1, "§a" + l.profile().name(), lore),
                        e -> preview(player, l.profile().id())));
            }
            return out;
        }));
    }

    private void preview(Player player, String id) {
        if (!allowed(player)) return;
        ProfileService.Plan plan;
        try {
            plan = profiles.plan(id);
        } catch (SettingException e) {
            Msg.err(player, e.getMessage());
            return;
        }
        List<Entry> entries = new ArrayList<>();
        entries.add(head(player, plan));
        for (String p : plan.problems()) entries.add(new Entry(Items.make(Material.BARRIER, 1, "§cProblem", LoreWrap.wrap("§7" + p, WRAP)), null));
        for (String s : plan.skipped()) entries.add(new Entry(Items.make(Material.GRAY_DYE, 1, "§7Left out", LoreWrap.wrap("§7" + s, WRAP)), null));
        for (ProfileService.Change c : plan.changes()) {
            boolean module = c.key().endsWith(".enabled");
            Material icon = !module ? Material.PAPER : c.to().equals("true") ? Material.LIME_DYE : Material.RED_DYE;
            entries.add(new Entry(Items.make(icon, 1, "§f" + c.key(), LoreWrap.wrap("§7" + profiles.describe(c), WRAP)), null));
        }
        MenuManager.push(player, MenuManager.paged("Preview: " + plan.profile().name(), entries));
    }

    private Entry head(Player player, ProfileService.Plan plan) {
        List<String> lore = new ArrayList<>();
        if (!plan.problems().isEmpty()) {
            lore.add("§7Solve the problems shown here first.");
            return new Entry(Items.make(Material.REDSTONE_BLOCK, 1, "§cCannot be applied", lore), null);
        }
        if (plan.changes().isEmpty()) return new Entry(Items.make(Material.EMERALD, 1, "§aThe server already matches", lore), null);
        lore.add("§7" + plan.changes().size() + " values change, listed here.");
        lore.add("§7Permissions, ranks and player data");
        lore.add("§7are never touched.");
        lore.add("§7/profiles undo puts it back.");
        lore.add("§eShift-click: apply");
        return new Entry(Items.make(Material.EMERALD_BLOCK, 1, "§aApply " + plan.profile().name(), lore), e -> {
            if (!e.getClick().isShiftClick() || !allowed(player)) return;
            MenuManager.close(player);
            try {
                command.apply(player, plan);
            } catch (SettingException x) {
                Msg.err(player, x.getMessage());
            }
        });
    }

    private static boolean allowed(Player player) {
        if (player.hasPermission(ProfileCommand.PERMISSION)) return true;
        Msg.err(player, "You don't have permission.");
        MenuManager.close(player);
        return false;
    }
}
