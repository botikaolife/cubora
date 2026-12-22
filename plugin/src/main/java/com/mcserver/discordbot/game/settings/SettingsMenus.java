package com.mcserver.discordbot.game.settings;

import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.settings.ModuleManager;
import com.mcserver.discordbot.settings.SettingDefinition;
import com.mcserver.discordbot.settings.SettingType;
import com.mcserver.discordbot.settings.SettingsAdmin;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The {@code /settings} screens: a list of modules, and one page per module for its numbers and switches.
 * Every click is checked against the permission again (it may have been taken away while the menu was open) and
 * every change goes through {@link SettingsAdmin}, the same path the command uses. Pages are redrawn from live
 * values after each click.
 */
public final class SettingsMenus {

    public static final String PERMISSION = "minecord.settings";

    private static final Map<String, String> ICONS = Map.ofEntries(
            Map.entry("homes", "RED_BED"), Map.entry("warps", "COMPASS"), Map.entry("spawn", "GRASS_BLOCK"),
            Map.entry("tpa", "ENDER_PEARL"), Map.entry("rtp", "ENDER_EYE"), Map.entry("economy", "GOLD_INGOT"),
            Map.entry("trade", "EMERALD"), Map.entry("kits", "CHEST"), Map.entry("stats", "BOOK"),
            Map.entry("moderation", "SHIELD"), Map.entry("activity", "WRITABLE_BOOK"), Map.entry("announcements", "BELL"), Map.entry("protection", "OAK_FENCE"), Map.entry("leveling", "EXPERIENCE_BOTTLE"));

    private final SettingsAdmin admin;

    public SettingsMenus(SettingsAdmin admin) {
        this.admin = admin;
    }

    public void openRoot(Player player) {
        MenuManager.open(player, MenuManager.paged("Minecord settings", () -> moduleEntries(player)));
    }

    // ---- module list ---------------------------------------------------------------------------------

    private List<MenuManager.Entry> moduleEntries(Player player) {
        List<MenuManager.Entry> entries = new ArrayList<>();
        for (SettingsAdmin.ModuleRow row : admin.modules()) {
            entries.add(new MenuManager.Entry(moduleItem(row), e -> onModuleClick(player, row, e)));
        }
        return entries;
    }

    private org.bukkit.inventory.ItemStack moduleItem(SettingsAdmin.ModuleRow row) {
        String id = row.module().id();
        Material icon = Material.matchMaterial(ICONS.getOrDefault(id, "PAPER"));
        List<String> lore = new ArrayList<>();
        lore.add("§7" + row.module().description());
        lore.add("§fStatus: " + statusColour(row.status()) + SettingsAdmin.statusText(row.status()));
        lore.add("§7Value: " + SettingsAdmin.sourceLabel(row.source()));
        lore.add("§7Works on: " + switch (row.module().side()) {
            case MINECRAFT -> "Minecraft";
            case DISCORD -> "Discord";
            case BOTH -> "Minecraft and Discord";
        });
        for (String extra : admin.relations(id, row.status())) lore.add("§8" + extra.strip());
        if (row.status() == SettingsAdmin.Status.UNAVAILABLE) {
            lore.add("§8" + (row.module().side() == com.mcserver.discordbot.settings.ModuleSide.MINECRAFT
                    ? "Not available in this build."
                    : "Needs the Discord bot to be running."));
        } else {
            lore.add("§eLeft-click: turn " + (row.enabled() ? "off" : "on"));
        }
        if (row.extraSettings() > 0) lore.add("§eRight-click: " + row.extraSettings() + " setting" + (row.extraSettings() == 1 ? "" : "s"));
        return Items.make(icon == null ? Material.PAPER : icon, 1,
                (row.status() == SettingsAdmin.Status.ON ? "§a" : "§c") + row.module().displayName(), lore);
    }

    private void onModuleClick(Player player, SettingsAdmin.ModuleRow row, InventoryClickEvent e) {
        if (!allowed(player)) return;
        ClickType click = e.getClick();
        if (click.isRightClick()) {
            if (row.extraSettings() > 0) MenuManager.push(player, modulePage(player, row.module().id()));
            else Msg.raw(player, "§7" + row.module().displayName() + " has no settings besides its switch.");
        } else if (click.isLeftClick()) {
            act(player, admin.adjust(row.module().enabledKey(), 0, false, actor(player)));
        }
    }

    // ---- one module ----------------------------------------------------------------------------------

    private MenuManager.Page modulePage(Player player, String moduleId) {
        String title = admin.module(moduleId).displayName();
        return MenuManager.paged(title, () -> settingEntries(player, moduleId));
    }

    private List<MenuManager.Entry> settingEntries(Player player, String moduleId) {
        List<MenuManager.Entry> entries = new ArrayList<>();
        SettingsAdmin.ModuleRow row = admin.row(moduleId);
        if (row == null) return entries;
        // The module's own switch comes first so the page is useful on its own.
        entries.add(new MenuManager.Entry(
                Items.make(row.enabled() ? Material.LIME_DYE : Material.GRAY_DYE, 1,
                        "§fSwitch: " + statusColour(row.status()) + SettingsAdmin.statusText(row.status()),
                        List.of("§7" + row.module().description(), "§7Value: " + SettingsAdmin.sourceLabel(row.source()),
                                "§eClick: turn " + (row.enabled() ? "off" : "on"), "§eQ: back to config.yml or default")),
                e -> onSettingClick(player, row.module().enabledKey(), e)));
        for (SettingsAdmin.SettingRow s : admin.settingsOf(moduleId)) {
            entries.add(new MenuManager.Entry(settingItem(s), e -> onSettingClick(player, s.def().key(), e)));
        }
        return entries;
    }

    private org.bukkit.inventory.ItemStack settingItem(SettingsAdmin.SettingRow s) {
        SettingDefinition def = s.def();
        Material icon = switch (def.type()) {
            case BOOLEAN -> Material.LEVER;
            case INT -> Material.REPEATER;
            case STRING -> Material.NAME_TAG;
        };
        List<String> lore = new ArrayList<>();
        lore.add("§7" + def.description());
        lore.add("§fValue: §e" + SettingsAdmin.displayValue(def, s.value()));
        lore.add("§7Default: " + SettingsAdmin.displayValue(def, def.defaultValue()) + " (" + SettingsAdmin.rangeText(def) + ")");
        lore.add("§7Value: " + SettingsAdmin.sourceLabel(s.source()));
        switch (def.type()) {
            case BOOLEAN -> lore.add("§eClick: turn " + (Boolean.parseBoolean(s.value()) ? "off" : "on"));
            case INT -> {
                long unit = SettingsAdmin.unit(def);
                lore.add("§eLeft-click: +" + unit + "   Right-click: -" + unit);
                lore.add("§eShift-click: " + (unit * 10) + " at a time");
            }
            case STRING -> lore.add("§eChange it with /settings set " + def.key() + " <text>");
        }
        lore.add("§eQ: back to config.yml or default");
        return Items.make(icon, 1, "§f" + def.key(), lore);
    }

    private void onSettingClick(Player player, String key, InventoryClickEvent e) {
        if (!allowed(player)) return;
        ClickType click = e.getClick();
        SettingDefinition def = admin.definition(key);
        if (def == null) return;
        if (click == ClickType.DROP || click == ClickType.CONTROL_DROP) {
            act(player, admin.reset(key, actor(player)));
        } else if (def.type() == SettingType.BOOLEAN) {
            if (click.isLeftClick() || click.isRightClick()) act(player, admin.adjust(key, 0, false, actor(player)));
        } else if (def.type() == SettingType.INT) {
            if (click.isLeftClick()) act(player, admin.adjust(key, 1, click.isShiftClick(), actor(player)));
            else if (click.isRightClick()) act(player, admin.adjust(key, -1, click.isShiftClick(), actor(player)));
        } else {
            act(player, admin.adjust(key, 0, false, actor(player))); // explains how to change text
        }
    }

    // ---- shared --------------------------------------------------------------------------------------

    private static boolean allowed(Player player) {
        if (player.hasPermission(PERMISSION)) return true;
        MenuManager.close(player);
        Msg.raw(player, "§cYou no longer have permission to change settings.");
        return false;
    }

    private static void act(Player player, ModuleManager.Result result) {
        Msg.raw(player, (result.ok() ? "§a" : "§c") + result.message());
        MenuManager.refresh(player);
    }

    private static String actor(Player player) {
        return player.getName();
    }

    private static String statusColour(SettingsAdmin.Status status) {
        return switch (status) {
            case ON -> "§a";
            case OFF -> "§7";
            case FAILED -> "§c";
            case PENDING -> "§e";
            case UNAVAILABLE -> "§8";
        };
    }
}
