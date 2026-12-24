package com.mcserver.discordbot.game.settings;

import com.mcserver.discordbot.cross.DiscordSettings;
import com.mcserver.discordbot.cross.GuildOptions;
import com.mcserver.discordbot.game.gui.ChatPrompt;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.worlds.WorldsModule;
import com.mcserver.discordbot.settings.FeatureList;
import com.mcserver.discordbot.settings.ModuleManager;
import com.mcserver.discordbot.settings.ModuleSide;
import com.mcserver.discordbot.settings.SettingDefinition;
import com.mcserver.discordbot.settings.SettingType;
import com.mcserver.discordbot.settings.SettingsAdmin;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The {@code /settings} screens: the features in the launcher's categories with a page of settings each, the settings
 * of every world, and those of every Discord server of the bot. Every click is checked against the permission again
 * (it may have been taken away while the menu was open), and every change goes the same way as the command, so the
 * launcher, the game and Discord always change the same value. Pages are redrawn from live values after each click.
 */
public final class SettingsMenus {

    public static final String PERMISSION = "minecord.settings";

    private static final Map<String, String> ICONS = Map.ofEntries(
            Map.entry("homes", "RED_BED"), Map.entry("warps", "COMPASS"), Map.entry("spawn", "GRASS_BLOCK"),
            Map.entry("tpa", "ENDER_PEARL"), Map.entry("rtp", "ENDER_EYE"), Map.entry("economy", "GOLD_INGOT"),
            Map.entry("trade", "EMERALD"), Map.entry("kits", "CHEST"), Map.entry("stats", "BOOK"),
            Map.entry("moderation", "SHIELD"), Map.entry("activity", "WRITABLE_BOOK"), Map.entry("announcements", "BELL"), Map.entry("protection", "OAK_FENCE"), Map.entry("leveling", "EXPERIENCE_BOTTLE"));

    private static final Map<String, Material> CATEGORY_ICONS = Map.ofEntries(
            Map.entry("basics", Material.COMPASS), Map.entry("social", Material.WRITABLE_BOOK), Map.entry("money", Material.GOLD_INGOT),
            Map.entry("goals", Material.EXPERIENCE_BOTTLE), Map.entry("protect", Material.SHIELD), Map.entry("modes", Material.DIAMOND_SWORD),
            Map.entry("staff", Material.COMMAND_BLOCK), Map.entry("extra", Material.REDSTONE), Map.entry("discord", Material.BELL),
            Map.entry("link", Material.LEAD));

    private final SettingsAdmin admin;
    private final Supplier<List<WorldsModule.View>> worlds;
    private final WorldChange changeWorld;
    private final Supplier<DiscordSettings> discord;
    private final Background background;

    /** Changes one thing in one world. */
    public interface WorldChange {
        ModuleManager.Result apply(String world, String what, String value, String actor);
    }

    /** Runs work on the database thread and hands its result back on the main thread; null when it failed. */
    public interface Background {
        <T> void run(Supplier<T> work, java.util.function.Consumer<T> then);
    }

    /** @param discord gives null while the bot is not set up */
    public SettingsMenus(SettingsAdmin admin, Supplier<List<WorldsModule.View>> worlds, WorldChange changeWorld, Supplier<DiscordSettings> discord, Background background) {
        this.admin = admin;
        this.worlds = worlds;
        this.changeWorld = changeWorld;
        this.discord = discord;
        this.background = background;
    }

    // ---- the first page ------------------------------------------------------------------------------

    public void openRoot(Player player) {
        MenuManager.open(player, MenuManager.paged("Cubora settings", () -> rootEntries(player)));
    }

    private List<MenuManager.Entry> rootEntries(Player player) {
        List<MenuManager.Entry> entries = new ArrayList<>();
        for (FeatureList.Category c : FeatureList.categories(admin.registry())) {
            long on = c.features().stream().filter(f -> admin.row(f.id()).status() == SettingsAdmin.Status.ON).count();
            entries.add(new MenuManager.Entry(Items.make(CATEGORY_ICONS.getOrDefault(c.id(), Material.CHEST), 1, "§e" + c.name(),
                    List.of("§7" + c.text(), "§f" + on + " of " + c.features().size() + " on")),
                    e -> push(player, MenuManager.paged(c.name(), () -> featureEntries(player, c)))));
        }
        for (WorldsModule.View w : worlds.get()) {
            entries.add(new MenuManager.Entry(Items.make(Material.GRASS_BLOCK, 1, "§aWorld: " + w.name(), List.of("§7Rules and features of this world only.")),
                    e -> push(player, MenuManager.paged(w.name(), () -> worldEntries(player, w.id())))));
        }
        entries.add(new MenuManager.Entry(Items.make(Material.NAME_TAG, 1, "§9Your Discord", List.of("§7Channels, roles, welcome, log, AutoMod and more", "§7for each Discord server of the bot.")),
                e -> openDiscord(player)));
        return entries;
    }

    // ---- features ------------------------------------------------------------------------------------

    private List<MenuManager.Entry> featureEntries(Player player, FeatureList.Category category) {
        List<MenuManager.Entry> entries = new ArrayList<>();
        for (FeatureList.Feature f : category.features()) {
            SettingsAdmin.ModuleRow row = admin.row(f.id());
            entries.add(new MenuManager.Entry(moduleItem(row, f), e -> onModuleClick(player, row, e)));
        }
        return entries;
    }

    private ItemStack moduleItem(SettingsAdmin.ModuleRow row, FeatureList.Feature words) {
        String id = row.module().id();
        Material icon = Material.matchMaterial(ICONS.getOrDefault(id, "PAPER"));
        List<String> lore = new ArrayList<>();
        lore.add("§7" + words.text());
        lore.add("§fStatus: " + statusColour(row.status()) + SettingsAdmin.statusText(row.status()));
        lore.add("§7Value: " + SettingsAdmin.sourceLabel(row.source()));
        for (String extra : admin.relations(id, row.status())) lore.add("§8" + extra.strip());
        if (row.status() == SettingsAdmin.Status.UNAVAILABLE) {
            lore.add("§8" + (row.module().side() == ModuleSide.MINECRAFT ? "Not available in this build." : "Needs the Discord bot to be running."));
        } else {
            lore.add("§eLeft-click: turn " + (row.enabled() ? "off" : "on"));
        }
        if (row.extraSettings() > 0) lore.add("§eRight-click: " + row.extraSettings() + " setting" + (row.extraSettings() == 1 ? "" : "s"));
        return Items.make(icon == null ? Material.PAPER : icon, 1, (row.status() == SettingsAdmin.Status.ON ? "§a" : "§c") + words.name(), lore);
    }

    private void onModuleClick(Player player, SettingsAdmin.ModuleRow row, InventoryClickEvent e) {
        ClickType click = e.getClick();
        if (click.isRightClick()) {
            if (row.extraSettings() > 0) push(player, modulePage(player, row.module().id()));
            else Msg.raw(player, "§7" + row.module().displayName() + " has no settings besides its switch.");
        } else if (click.isLeftClick() && allowed(player)) {
            act(player, admin.adjust(row.module().enabledKey(), 0, false, player.getName()));
        }
    }

    private MenuManager.Page modulePage(Player player, String moduleId) {
        return MenuManager.paged(FeatureList.of(admin.module(moduleId)).name(), () -> settingEntries(player, moduleId));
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

    private ItemStack settingItem(SettingsAdmin.SettingRow s) {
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
            case STRING -> lore.add("§eClick: type a new text in chat");
        }
        lore.add("§eQ: back to config.yml or default");
        return Items.make(icon, 1, "§f" + def.key(), lore);
    }

    private void onSettingClick(Player player, String key, InventoryClickEvent e) {
        if (!allowed(player)) return;
        ClickType click = e.getClick();
        SettingDefinition def = admin.definition(key);
        if (def == null) return;
        if (isReset(click)) {
            act(player, admin.reset(key, player.getName()));
        } else if (def.type() == SettingType.BOOLEAN) {
            if (click.isLeftClick() || click.isRightClick()) act(player, admin.adjust(key, 0, false, player.getName()));
        } else if (def.type() == SettingType.INT) {
            if (click.isLeftClick()) act(player, admin.adjust(key, 1, click.isShiftClick(), player.getName()));
            else if (click.isRightClick()) act(player, admin.adjust(key, -1, click.isShiftClick(), player.getName()));
        } else {
            ChatPrompt.ask(player, def.description(), text -> {
                if (!allowed(player)) return;
                say(player, text.isEmpty() ? admin.reset(key, player.getName()) : admin.set(key, text, player.getName()));
                openRoot(player);
                MenuManager.push(player, modulePage(player, def.moduleId()));
            });
        }
    }

    // ---- one world -----------------------------------------------------------------------------------

    private List<MenuManager.Entry> worldEntries(Player player, String id) {
        List<MenuManager.Entry> entries = new ArrayList<>();
        WorldsModule.View world = worlds.get().stream().filter(w -> w.id().equals(id)).findFirst().orElse(null);
        if (world == null) return entries;
        for (WorldsModule.RuleView r : world.rules()) {
            boolean choice = !r.options().isEmpty();
            boolean on = r.value().equals("on");
            entries.add(new MenuManager.Entry(Items.make(choice ? Material.REPEATER : on ? Material.LIME_DYE : Material.GRAY_DYE, 1, "§f" + r.name(),
                    List.of("§7" + r.about(), "§fValue: §e" + r.labels().getOrDefault(r.value(), r.value()), choice ? "§eClick: choose" : "§eClick: turn " + (on ? "off" : "on"))), e -> {
                if (choice) push(player, optionPage(player, r.name(), r.options(), o -> r.labels().getOrDefault(o, o), r.value(), o -> inWorld(player, id, r.id(), o)));
                else inWorld(player, id, r.id(), on ? "off" : "on");
            }));
        }
        for (WorldsModule.FeatureView f : world.features()) {
            FeatureList.Feature words = FeatureList.of(admin.module(f.id()));
            entries.add(new MenuManager.Entry(Items.make(f.locked() ? Material.BARRIER : f.on() ? Material.LIME_DYE : Material.GRAY_DYE, 1, (f.on() ? "§a" : "§c") + words.name(),
                    List.of("§7" + words.text(), f.locked() ? "§8This can't be changed in this world." : "§eClick: turn " + (f.on() ? "off" : "on") + " in this world")), e -> {
                if (!f.locked()) inWorld(player, id, f.id(), f.on() ? "off" : "on");
            }));
        }
        return entries;
    }

    private void inWorld(Player player, String world, String what, String value) {
        if (!allowed(player)) return;
        if (!player.hasPermission(WorldsModule.ADMIN)) Msg.raw(player, "§cYou may not change the settings of a world.");
        else act(player, changeWorld.apply(world, what, value, player.getName()));
    }

    /** Choosing goes back to the page before. */
    private MenuManager.Page optionPage(Player player, String title, List<String> options, Function<String, String> name, String now, java.util.function.Consumer<String> then) {
        List<MenuManager.Entry> entries = options.stream().map(o -> new MenuManager.Entry(
                Items.make(o.equals(now) ? Material.LIME_DYE : Material.PAPER, 1, (o.equals(now) ? "§a" : "§f") + name.apply(o), List.of("§eClick: choose")), e -> {
                    MenuManager.back(player);
                    then.accept(o);
                })).toList();
        return MenuManager.paged(title, entries);
    }

    // ---- Discord -------------------------------------------------------------------------------------

    /** One Discord server as it was read; written again after each change. */
    private static final class Read {
        private final DiscordSettings.Server server;
        private Map<String, String> values = new HashMap<>();

        private Read(DiscordSettings.Server server) {
            this.server = server;
        }
    }

    public void openDiscord(Player player) {
        if (!allowed(player)) return;
        DiscordSettings now = discord.get();
        List<DiscordSettings.Server> servers = now == null ? null : now.servers();
        if (servers == null || servers.isEmpty()) {
            Msg.raw(player, "§c" + (now == null ? "This server has no Discord bot yet. The launcher's Discord page helps with that."
                    : servers == null ? "The Discord bot is not connected right now." : "The Discord bot is in no Discord server yet. Invite it first."));
            return;
        }
        if (servers.size() == 1) {
            readServer(player, now, servers.get(0));
            return;
        }
        push(player, MenuManager.paged("Your Discord", servers.stream().map(s -> new MenuManager.Entry(
                Items.make(Material.NAME_TAG, 1, "§9" + s.name(), List.of("§eClick: open")), e -> readServer(player, now, s))).toList()));
    }

    private void readServer(Player player, DiscordSettings now, DiscordSettings.Server server) {
        background.run(() -> now.values(server.id()), values -> {
            if (!player.isOnline() || values == null) {
                if (player.isOnline()) Msg.raw(player, "§cThe settings could not be read. Try again.");
                return;
            }
            Read read = new Read(server);
            read.values = values;
            MenuManager.push(player, MenuManager.paged(server.name(), () -> groupEntries(player, now, read)));
        });
    }

    private List<MenuManager.Entry> groupEntries(Player player, DiscordSettings now, Read read) {
        return now.groups().stream().map(g -> {
            List<String> lore = new ArrayList<>();
            if (!g.about().isEmpty()) lore.add("§7" + g.about());
            lore.add(now.running(g) ? "§eClick: open" : "§cOff for the whole Minecraft server.");
            return new MenuManager.Entry(Items.make(now.running(g) ? Material.BOOK : Material.GRAY_DYE, 1, "§9" + g.name(), lore),
                    e -> push(player, MenuManager.paged(g.name(), () -> optionEntries(player, now, read, g))));
        }).toList();
    }

    private List<MenuManager.Entry> optionEntries(Player player, DiscordSettings now, Read read, GuildOptions.Group group) {
        List<MenuManager.Entry> entries = new ArrayList<>();
        for (GuildOptions.Option o : group.options()) {
            String value = read.values.getOrDefault(o.key(), o.fallback());
            boolean on = value.equals("on");
            Material icon = switch (o.type()) {
                case SWITCH -> on ? Material.LIME_DYE : Material.GRAY_DYE;
                case NUMBER, CHOICE -> Material.REPEATER;
                case TEXT -> Material.NAME_TAG;
                case CHANNEL, CATEGORY, CHANNELS -> Material.OAK_SIGN;
                case ROLE, ROLES -> Material.LEATHER_HELMET;
            };
            List<String> lore = new ArrayList<>();
            if (!o.about().isEmpty()) lore.add("§7" + o.about());
            lore.add("§fValue: §e" + now.describe(read.server.id(), o, value));
            lore.add(switch (o.type()) {
                case SWITCH -> "§eClick: turn " + (on ? "off" : "on");
                case NUMBER -> "§eClick: type a number from " + o.min() + " to " + o.max();
                case TEXT -> "§eClick: type a new text in chat";
                default -> "§eClick: choose";
            });
            lore.add("§eQ: back to the default");
            entries.add(new MenuManager.Entry(Items.make(icon, 1, "§f" + o.name(), lore), e -> onOption(player, now, read, group, o, value, e.getClick())));
        }
        return entries;
    }

    private void onOption(Player player, DiscordSettings now, Read read, GuildOptions.Group group, GuildOptions.Option o, String value, ClickType click) {
        if (isReset(click)) {
            onDiscord(player, now, read, o, "", null);
            return;
        }
        switch (o.type()) {
            case SWITCH -> onDiscord(player, now, read, o, value.equals("on") ? "off" : "on", null);
            case CHOICE -> push(player, optionPage(player, o.name(), o.choices(), c -> c, value, c -> onDiscord(player, now, read, o, c, null)));
            case NUMBER, TEXT -> ChatPrompt.ask(player, o.name() + (o.about().isEmpty() ? "" : ". " + o.about()), text -> onDiscord(player, now, read, o, text, () -> {
                openRoot(player);
                MenuManager.push(player, MenuManager.paged(read.server.name(), () -> groupEntries(player, now, read)));
                MenuManager.push(player, MenuManager.paged(group.name(), () -> optionEntries(player, now, read, group)));
            }));
            case CHANNEL, CATEGORY, ROLE -> {
                List<DiscordSettings.Choice> all = now.choices(read.server.id(), o);
                if (all.isEmpty()) Msg.raw(player, "§cThere is nothing on that Discord server that fits. Check the bot's rights there.");
                else push(player, optionPage(player, o.name(), all.stream().map(DiscordSettings.Choice::id).toList(), id -> now.name(read.server.id(), id), value,
                        id -> onDiscord(player, now, read, o, id, null)));
            }
            case CHANNELS, ROLES -> push(player, MenuManager.paged(o.name(), () -> manyEntries(player, now, read, o)));
        }
    }

    /** Several channels or roles: each click adds or removes one. */
    private List<MenuManager.Entry> manyEntries(Player player, DiscordSettings now, Read read, GuildOptions.Option o) {
        Set<String> chosen = new LinkedHashSet<>(Arrays.asList(read.values.getOrDefault(o.key(), "").split(",")));
        chosen.remove("");
        return now.choices(read.server.id(), o).stream().map(c -> {
            boolean in = chosen.contains(c.id());
            return new MenuManager.Entry(Items.make(in ? Material.LIME_DYE : Material.GRAY_DYE, 1, (in ? "§a" : "§f") + c.name(), List.of("§eClick: " + (in ? "take off" : "add"))), e -> {
                Set<String> next = new LinkedHashSet<>(chosen);
                if (!next.remove(c.id())) next.add(c.id());
                onDiscord(player, now, read, o, String.join(",", next), null);
            });
        }).toList();
    }

    private void onDiscord(Player player, DiscordSettings now, Read read, GuildOptions.Option o, String value, Runnable then) {
        if (!allowed(player)) return;
        UUID who = player.getUniqueId();
        String name = player.getName();
        record Outcome(ModuleManager.Result result, Map<String, String> values) { }
        background.run(() -> new Outcome(now.set(read.server.id(), o.key(), value, who, name), now.values(read.server.id())), done -> {
            if (!player.isOnline()) return;
            if (done == null) {
                Msg.raw(player, "§cThat did not work. See the server log.");
                return;
            }
            say(player, done.result());
            if (done.values() != null) read.values = done.values();
            if (then != null) then.run();
            else if (MenuManager.isOpen(player)) MenuManager.refresh(player);
        });
    }

    // ---- shared --------------------------------------------------------------------------------------

    private static boolean isReset(ClickType click) {
        return click == ClickType.DROP || click == ClickType.CONTROL_DROP;
    }

    private static void push(Player player, MenuManager.Page page) {
        if (allowed(player)) MenuManager.push(player, page);
    }

    private static boolean allowed(Player player) {
        if (player.hasPermission(PERMISSION)) return true;
        MenuManager.close(player);
        Msg.raw(player, "§cYou no longer have permission to change settings.");
        return false;
    }

    private static void say(Player player, ModuleManager.Result result) {
        Msg.raw(player, (result.ok() ? "§a" : "§c") + result.message());
    }

    private static void act(Player player, ModuleManager.Result result) {
        say(player, result);
        MenuManager.refresh(player);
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
