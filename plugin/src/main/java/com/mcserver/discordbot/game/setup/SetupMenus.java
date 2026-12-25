package com.mcserver.discordbot.game.setup;

import com.mcserver.discordbot.game.panel.PanelQuestion;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.LoreWrap;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.settings.MinecraftSetup;
import com.mcserver.discordbot.settings.SettingException;
import com.mcserver.discordbot.settings.SettingsAdmin;
import com.mcserver.discordbot.settings.SetupPresets;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The {@code /setup} screens: welcome, preset, review, done. Each wizard run owns one {@link MinecraftSetup.Draft}
 * that the pages share; nothing is changed until Apply is clicked. The permission is checked again on every click
 * and all behaviour lives in {@link MinecraftSetup}. Right-clicking a module in the review opens its page (3B):
 * commands, the config.yml values that tune it (read-only), the permissions that change it and the data it keeps.
 */
public final class SetupMenus {

    public static final String PERMISSION = "cubora.setup";

    private static final Map<String, String> ICONS = Map.ofEntries(
            Map.entry("homes", "RED_BED"), Map.entry("warps", "COMPASS"), Map.entry("spawn", "GRASS_BLOCK"),
            Map.entry("tpa", "ENDER_PEARL"), Map.entry("rtp", "ENDER_EYE"), Map.entry("economy", "GOLD_INGOT"),
            Map.entry("trade", "EMERALD"), Map.entry("kits", "CHEST"), Map.entry("stats", "BOOK"),
            Map.entry("moderation", "SHIELD"), Map.entry("activity", "WRITABLE_BOOK"), Map.entry("announcements", "BELL"), Map.entry("protection", "OAK_FENCE"),
            Map.entry("adminutils", "DIAMOND_PICKAXE"), Map.entry("social", "PLAYER_HEAD"), Map.entry("mail", "PAPER"),
            Map.entry("chat", "OAK_SIGN"), Map.entry("chatfilter", "BARRIER"), Map.entry("visuals", "PAINTING"),
            Map.entry("staff", "IRON_HELMET"), Map.entry("reports", "BOOK"), Map.entry("appeals", "WRITTEN_BOOK"),
            Map.entry("claims", "GOLDEN_SHOVEL"), Map.entry("blocklog", "SPYGLASS"),
            Map.entry("rewards", "CLOCK"), Map.entry("banknotes", "PAPER"), Map.entry("shop", "EMERALD_BLOCK"),
            Map.entry("bounties", "SKELETON_SKULL"), Map.entry("bank", "GOLD_BLOCK"), Map.entry("auction", "ANVIL"),
            Map.entry("jobs", "IRON_PICKAXE"), Map.entry("quests", "MAP"), Map.entry("achievements", "NETHER_STAR"),
            Map.entry("seasons", "SUNFLOWER"), Map.entry("crates", "ENDER_CHEST"), Map.entry("backpacks", "ENDER_CHEST"), Map.entry("workstations", "CRAFTING_TABLE"), Map.entry("panel", "PAINTING"), Map.entry("combatlog", "IRON_SWORD"),
            Map.entry("worldrules", "GLOBE_BANNER_PATTERN"), Map.entry("hearts", "REDSTONE"), Map.entry("hardcore", "WITHER_SKELETON_SKULL"),
            Map.entry("plots", "BRICKS"), Map.entry("islands", "OAK_SAPLING"), Map.entry("mines", "STONE_PICKAXE"),
            Map.entry("factions", "IRON_SWORD"), Map.entry("roleplay", "FEATHER"));

    private static final int WRAP = 38;

    private final MinecraftSetup setup;
    private final PanelQuestion panel;
    /** Reads a key under {@code gameplay.} in config.yml as text, null when absent. Display only. */
    private final Function<String, String> configLookup;

    /** @param panel the question whether players see the panel, which is asked only once */
    public SetupMenus(MinecraftSetup setup, Function<String, String> configLookup, PanelQuestion panel) {
        this.panel = panel;
        this.setup = setup;
        this.configLookup = configLookup;
    }

    /** Starts a fresh wizard run for this player. */
    public void open(Player player) {
        MinecraftSetup.Draft draft = setup.newDraft();
        MenuManager.open(player, welcome(draft));
    }

    // ---- 1. welcome ----------------------------------------------------------------------------------

    private MenuManager.Page welcome(MinecraftSetup.Draft draft) {
        return player -> {
            MenuManager.Menu menu = new MenuManager.Menu("Cubora setup", 3);
            MinecraftSetup.Status status = setup.status();
            List<String> lore = new ArrayList<>();
            lore.addAll(LoreWrap.wrap("§7Choose which Minecraft features this server uses. You review everything before anything changes.", WRAP));
            lore.add("");
            lore.add(status.completed()
                    ? "§aSetup was completed (" + status.preset() + ") by " + status.by() + " on " + date(status.at()) + "."
                    : "§eSetup has not been completed yet.");
            lore.add("§7Discord has its own /setup in Discord.");
            menu.set(11, Items.make(Material.WRITABLE_BOOK, 1, "§6Cubora setup", lore), null);
            menu.set(15, Items.make(Material.LIME_DYE, "§aStart", "§7Choose a starting point"),
                    e -> { if (allowed(player)) MenuManager.push(player, presets(draft)); });
            return menu;
        };
    }

    // ---- 2. preset -----------------------------------------------------------------------------------

    private MenuManager.Page presets(MinecraftSetup.Draft draft) {
        return player -> {
            MenuManager.Menu menu = new MenuManager.Menu("Setup: starting point", 3);
            int[] slots = {9, 11, 13, 15, 17};
            List<SetupPresets.Preset> all = setup.presets();
            for (int i = 0; i < all.size() && i < slots.length; i++) {
                SetupPresets.Preset preset = all.get(i);
                List<String> lore = new ArrayList<>(LoreWrap.wrap("§7" + preset.description(), WRAP));
                if (preset.id().equals(draft.presetId())) lore.add("§aChosen");
                lore.add("§eClick: choose and review");
                menu.set(slots[i], Items.make(presetIcon(preset), 1, "§f" + preset.name(), lore), e -> {
                    if (!allowed(player)) return;
                    try {
                        setup.choose(draft, preset.id());
                    } catch (SettingException ex) {
                        Msg.raw(player, "§c" + ex.getMessage());
                        return;
                    }
                    MenuManager.push(player, review(draft));
                });
            }
            return menu;
        };
    }

    private static Material presetIcon(SetupPresets.Preset preset) {
        return switch (preset.id()) {
            case "full" -> Material.DIAMOND;
            case "essentials" -> Material.IRON_INGOT;
            case "minimal" -> Material.COPPER_INGOT;
            case "protected" -> Material.GOLDEN_SHOVEL;
            default -> Material.PAPER;
        };
    }

    // ---- 3. review -----------------------------------------------------------------------------------

    private MenuManager.Page review(MinecraftSetup.Draft draft) {
        return player -> {
            MenuManager.Menu menu = new MenuManager.Menu("Setup: review", 6);
            List<MinecraftSetup.Line> lines = setup.preview(draft);
            int changes = 0;
            for (MinecraftSetup.Line line : lines) if (line.changes()) changes++;
            for (int i = 0; i < lines.size() && i < 45; i++) {
                MinecraftSetup.Line line = lines.get(i);
                menu.set(i, moduleItem(line), e -> {
                    if (!allowed(player)) return;
                    if (e.getClick().isRightClick()) {
                        if (ModuleGuide.find(line.module().id()) != null) MenuManager.push(player, modulePage(draft, line.module().id()));
                        return;
                    }
                    try {
                        setup.toggle(draft, line.module().id());
                    } catch (SettingException ex) {
                        Msg.raw(player, "§c" + ex.getMessage());
                    }
                    MenuManager.refresh(player);
                });
            }
            int bottom = menu.bottomRow();
            menu.set(bottom + 1, Items.make(Material.PAPER, 1, "§6Preset: " + presetName(draft),
                    LoreWrap.wrap("§7Left-click a module to turn it on or off before applying, right-click to see its commands, settings and data. Nothing changes until you click Apply. Turning a module off never deletes its data.", WRAP)), null);
            List<String> problems = setup.dependencyProblems(draft);
            if (!problems.isEmpty()) {
                List<String> lore = new ArrayList<>();
                for (String p : problems) lore.addAll(LoreWrap.wrap("§e" + p, WRAP));
                lore.addAll(LoreWrap.wrap("§7Applying anyway leaves those modules off.", WRAP));
                menu.set(bottom + 2, Items.make(Material.YELLOW_CONCRETE, 1, "§eCheck these first", lore), null);
            }
            if (changes == 0) {
                menu.set(bottom + 6, Items.make(Material.EMERALD_BLOCK, "§aFinish", "§7No module changes.", "§eClick: finish setup"),
                        e -> applyClick(player, draft));
            } else {
                menu.set(bottom + 6, Items.make(Material.EMERALD_BLOCK, "§aApply " + changes + " change" + (changes == 1 ? "" : "s"),
                        "§7Switch the modules shown in green or red.", "§eClick: apply now"),
                        e -> applyClick(player, draft));
            }
            return menu;
        };
    }

    private static org.bukkit.inventory.ItemStack moduleItem(MinecraftSetup.Line line) {
        Material icon = Material.matchMaterial(ICONS.getOrDefault(line.module().id(), "PAPER"));
        List<String> lore = new ArrayList<>(LoreWrap.wrap("§7" + line.module().description(), WRAP));
        lore.add("§fNow: " + (line.current() ? "§aon" : "§7off"));
        String name;
        if (line.status() == SettingsAdmin.Status.UNAVAILABLE) {
            lore.add("§8Not available in this build; setup leaves it alone.");
            name = "§8" + line.module().displayName();
        } else if (line.changes()) {
            lore.add("§fAfter apply: " + (line.target() ? "§a§lon" : "§c§loff") + (line.tweaked() ? " §7(your change)" : ""));
            lore.add("§eLeft-click: " + (line.target() ? "keep it off" : "keep it on"));
            name = (line.target() ? "§a" : "§c") + line.module().displayName();
        } else {
            lore.add("§7After apply: no change" + (line.tweaked() ? " (your change)" : ""));
            lore.add("§eLeft-click: turn " + (line.target() ? "off" : "on"));
            name = "§f" + line.module().displayName();
        }
        if (ModuleGuide.find(line.module().id()) != null) lore.add("§eRight-click: details");
        return Items.make(icon == null ? Material.PAPER : icon, 1, name, lore);
    }

    private String presetName(MinecraftSetup.Draft draft) {
        SetupPresets.Preset preset = SetupPresets.find(draft.presetId());
        return (preset == null ? draft.presetId() : preset.name()) + (draft.tweaks().isEmpty() ? "" : " + your changes");
    }

    // ---- 3b. one module's page -----------------------------------------------------------------------

    private MenuManager.Page modulePage(MinecraftSetup.Draft draft, String moduleId) {
        return player -> {
            MinecraftSetup.Line line = setup.line(draft, moduleId);
            ModuleGuide.Guide guide = ModuleGuide.find(moduleId);
            if (line == null || guide == null) return null; // nothing to show: the menu closes
            MenuManager.Menu menu = new MenuManager.Menu("Setup: " + line.module().displayName(), 4);
            Material icon = Material.matchMaterial(ICONS.getOrDefault(moduleId, "PAPER"));

            List<String> head = new ArrayList<>(LoreWrap.wrap("§7" + line.module().description(), WRAP));
            head.add("§fNow: " + (line.current() ? "§aon" : "§7off"));
            head.add(line.changes()
                    ? "§fAfter apply: " + (line.target() ? "§a§lon" : "§c§loff") + (line.tweaked() ? " §7(your change)" : "")
                    : "§7After apply: no change");
            if (guide.note() != null) head.addAll(LoreWrap.wrap("§8" + guide.note(), WRAP));
            menu.set(4, Items.make(icon == null ? Material.PAPER : icon, 1, "§6" + line.module().displayName(), head), null);

            if (line.status() == SettingsAdmin.Status.UNAVAILABLE) {
                menu.set(10, Items.make(Material.BARRIER, "§8Not available", "§7Not available in this build;", "§7setup leaves it alone."), null);
            } else {
                boolean on = line.target();
                menu.set(10, Items.make(on ? Material.LIME_DYE : Material.GRAY_DYE, 1, on ? "§aWill be on" : "§7Will be off",
                        List.of("§7Applies only when you click Apply.", "§eClick: turn " + (on ? "off" : "on"))), e -> {
                    if (!allowed(player)) return;
                    try {
                        setup.toggle(draft, moduleId);
                    } catch (SettingException ex) {
                        Msg.raw(player, "§c" + ex.getMessage());
                    }
                    MenuManager.refresh(player);
                });
            }

            List<String> commands = guide.commands();
            menu.set(12, Items.make(Material.COMMAND_BLOCK, 1, "§6Commands",
                    commands.isEmpty() ? List.of("§7None.") : LoreWrap.wrap("§f" + String.join("  ", commands), WRAP)), null);

            List<String> tuning = new ArrayList<>();
            for (String key : guide.configKeys()) {
                String value = configLookup.apply(key);
                tuning.add("§7" + key + " §f" + (value == null ? "§8default" : value));
            }
            if (tuning.isEmpty()) tuning.add("§7Nothing is tuned in config.yml.");
            else {
                tuning.add("");
                tuning.addAll(LoreWrap.wrap("§8Shown for reading. Edit gameplay: in config.yml, then run /cubora reload.", WRAP));
            }
            menu.set(14, Items.make(Material.COMPARATOR, 1, "§6Settings in config.yml", capped(tuning)), null);

            List<String> data = new ArrayList<>();
            for (ModuleGuide.Data d : guide.data()) data.addAll(LoreWrap.wrap("§7" + d.what() + " (" + d.table() + ")", WRAP));
            if (data.isEmpty()) data.add("§7Nothing is stored.");
            else data.addAll(LoreWrap.wrap("§aKept when the module is switched off. Never deleted.", WRAP));
            menu.set(16, Items.make(Material.ENDER_CHEST, 1, "§6Data", capped(data)), null);

            List<String> perms = new ArrayList<>();
            for (String perm : guide.permissions()) perms.add("§f" + perm);
            for (String pattern : guide.patterns()) perms.addAll(LoreWrap.wrap("§f" + pattern, WRAP));
            if (perms.isEmpty()) perms.add("§7No extra permissions.");
            menu.set(22, Items.make(Material.NAME_TAG, 1, "§6Permissions that change it", capped(perms)), null);
            return menu;
        };
    }

    private static List<String> capped(List<String> lines) {
        return lines.size() > 30 ? lines.subList(0, 30) : lines;
    }

    // ---- 4. apply and done ---------------------------------------------------------------------------

    private void applyClick(Player player, MinecraftSetup.Draft draft) {
        if (!allowed(player)) return;
        MinecraftSetup.Outcome outcome = setup.apply(draft, player.getName());
        MenuManager.open(player, done(outcome)); // a new chain: Back must not lead to a review that is now out of date
    }

    private MenuManager.Page done(MinecraftSetup.Outcome outcome) {
        return player -> {
            MenuManager.Menu menu = new MenuManager.Menu("Setup: result", 3);
            List<String> lore = new ArrayList<>();
            lore.add(outcome.completed() ? "§aSetup completed." : "§cSetup is not complete.");
            lore.add("§7Changed: " + outcome.changed().size() + "   Already right: " + outcome.unchanged()
                    + "   Failed: " + outcome.failed().size());
            if (outcome.warning() != null) lore.addAll(LoreWrap.wrap("§e" + outcome.warning(), WRAP));
            menu.set(11, Items.make(outcome.completed() ? Material.LIME_CONCRETE : Material.RED_CONCRETE, 1, "§6Result", lore), null);
            List<String> detail = new ArrayList<>();
            for (String line : outcome.changed()) detail.addAll(LoreWrap.wrap("§a" + line, WRAP));
            for (String line : outcome.failed()) detail.addAll(LoreWrap.wrap("§c" + line, WRAP));
            if (detail.isEmpty()) detail.add("§7Nothing needed to change.");
            if (!outcome.failed().isEmpty()) detail.add("§7Nothing was rolled back. Run /setup again or use /settings.");
            // Once, unless somebody was asked in the chat already.
            if (panel.open()) {
                menu.set(4, Items.make(Material.PAINTING, 1, "§6A panel at the right side?", LoreWrap.wrap("§7Players would see their name, world and more there. Title, colour and lines are in /settings, and every player can hide it.", WRAP)), null);
                menu.set(3, Items.make(Material.LIME_DYE, "§aYes, show it"), e -> choosePanel(player, "on"));
                menu.set(5, Items.make(Material.GRAY_DYE, "§7No, thanks"), e -> choosePanel(player, "off"));
            }
            menu.set(15, Items.make(Material.BOOK, 1, "§6Details", detail.size() > 30 ? detail.subList(0, 30) : detail), null);
            return menu;
        };
    }

    private void choosePanel(Player player, String value) {
        if (!allowed(player)) return;
        panel.done();
        player.performCommand("settings set panel.enabled " + value);
        MenuManager.refresh(player);
    }

    // ---- shared --------------------------------------------------------------------------------------

    private static boolean allowed(Player player) {
        if (player.hasPermission(PERMISSION)) return true;
        MenuManager.close(player);
        Msg.raw(player, "§cYou no longer have permission to run setup.");
        return false;
    }

    private static String date(long epochMillis) {
        return epochMillis <= 0 ? "an unknown date" : Instant.ofEpochMilli(epochMillis).toString().substring(0, 10);
    }
}
