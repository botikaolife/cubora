package com.mcserver.discordbot.game.custom;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.custom.MenuDef.Item;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.LoreWrap;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The {@code menus} module: chest menus from {@code custom/menus.yml}, opened with {@code /menu <name>}, a custom command
 * or a rule. {@code /menu edit} changes one by clicking its slots. Main thread.
 */
public final class MenusModule implements CommandExecutor, TabCompleter {

    static final String ID = "menus";
    public static final String USE = "minecord.menus";
    public static final String ADMIN = "minecord.menus.admin";
    private static final long CLICK_MILLIS = 250;
    private static final List<String> STAFF = List.of("create", "edit", "item", "title", "rows", "permission", "template", "copy", "delete", "reload", "help");
    private static final List<String> OPTIONS = List.of("name", "icon", "amount", "lore", "do", "if", "cooldown", "once", "close", "move", "clear");

    private final Plugin plugin;
    private final Database db;
    private final CustomFile<MenuDef> file;
    private final AutoStore store;
    private final PlayerScripts scripts;
    private final Templates templates;
    private final Editing<MenuDef> editing;
    private final Map<UUID, Long> clicked = new HashMap<>();
    private boolean on;

    public MenusModule(Plugin plugin, Database db, CustomFile<MenuDef> file, AutoStore store, ScriptRunner runner, Templates templates, AuditLog audit) {
        this.plugin = plugin;
        this.db = db;
        this.file = file;
        this.store = store;
        this.scripts = new PlayerScripts(plugin, db, store, runner);
        this.templates = templates;
        this.editing = new Editing<>(file, templates, "menu", m -> m.items().values().stream().flatMap(i -> i.steps().stream()).toList(), audit, () -> { });
        runner.menus(this::open);
    }

    public void start() {
        on = true;
        file.reload();
    }

    public void stop() {
        on = false;
        clicked.clear();
        scripts.runner.stop(ID, null, "the server or the module was stopped");
    }

    public boolean reload() {
        return file.reload();
    }

    /** Opens a menu. Answers why not, or null. */
    private String open(Player p, String id) {
        if (!on) return "menus are switched off";
        MenuDef def = file.get(id);
        if (def == null) return "there is no menu called " + id;
        if (!may(p, def)) {
            Msg.err(p, "You can't open that menu.");
            return null;
        }
        MenuManager.push(p, player -> {
            MenuDef now = file.get(id);
            return !on || now == null || !may(player, now) ? null : render(player, now);
        });
        return null;
    }

    private static boolean may(Player p, MenuDef def) {
        return def.permission().isEmpty() || p.hasPermission(def.permission());
    }

    private MenuManager.Menu render(Player p, MenuDef def) {
        Map<String, String> v = scripts.runner.values(p, Map.of());
        MenuManager.Menu m = new MenuManager.Menu(Template.chat(def.title(), v), def.rows());
        for (Item i : def.items().values()) {
            if (scripts.fits(p, i.conditions())) m.set(i.slot() - 1, icon(i, v, List.of()), i.steps().isEmpty() ? null : e -> click((Player) e.getWhoClicked(), def.id(), i));
        }
        return m;
    }

    private static org.bukkit.inventory.ItemStack icon(Item i, Map<String, String> v, List<String> more) {
        List<String> lore = new ArrayList<>();
        for (String l : i.lore()) lore.add(Template.chat(l, v));
        lore.addAll(more);
        return Items.make(Material.matchMaterial(i.icon()), i.amount(), Template.chat(i.name(), v), lore);
    }

    private void click(Player p, String id, Item shown) {
        long now = System.currentTimeMillis();
        Long last = clicked.put(p.getUniqueId(), now);
        if (last != null && now - last < CLICK_MILLIS) return;
        // What was shown may have changed, and so may the player.
        MenuDef def = file.get(id);
        if (!on || def == null || !may(p, def) || !p.hasPermission(USE) || !shown.equals(def.items().get(shown.slot())) || !scripts.fits(p, shown.conditions())) {
            MenuManager.refresh(p);
            return;
        }
        // Opening another menu keeps this one behind its Back button.
        if (shown.close() && shown.steps().stream().noneMatch(s -> s.kind() == Step.Kind.MENU)) MenuManager.close(p);
        scripts.run(ID, "menu:" + id + "/" + shown.slot(), plain(shown.name(), def.title()), p, shown.steps(), shown.cooldown(), shown.once(), Map.of());
    }

    private static String plain(String name, String title) {
        String text = name.isBlank() ? title : name;
        return Template.chat(text, Map.of());
    }

    // ---- /menu

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (STAFF.contains(sub) && sender.hasPermission(ADMIN)) {
            staff(sender, sub, args);
            return true;
        }
        if (sub.isEmpty()) {
            List<String> names = file.all().values().stream().filter(m -> !(sender instanceof Player p) || may(p, m)).map(MenuDef::id).toList();
            // With one menu nobody has to know its name.
            if (names.size() == 1 && sender instanceof Player p && !sender.hasPermission(ADMIN)) open(p, names.get(0));
            else Msg.info(sender, names.isEmpty() ? "There are no menus." : "Menus: §f" + String.join("§7, §f", names) + "§7. Open one with /menu <name>.");
            if (sender.hasPermission(ADMIN)) {
                Msg.info(sender, "Staff: /menu create <name> <rows> <title>, /menu edit <name>, /menu template, /menu help.");
                file.problems().forEach((id, why) -> Msg.err(sender, id + " can't be read: " + why));
            }
            return true;
        }
        if (!(sender instanceof Player p)) {
            Msg.err(sender, "Only players can open a menu.");
            return true;
        }
        String no = open(p, sub);
        if (no != null) Msg.err(p, "That did not work: " + no + ".");
        return true;
    }

    private void staff(CommandSender by, String sub, String[] args) {
        String id = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        String text = Lookup.rest(args, 2);
        switch (sub) {
            case "reload" -> {
                templates.reload();
                if (reload()) Msg.ok(by, "Read menus.yml again.");
                else Msg.err(by, "menus.yml could not be read. The menus from before stay in use; see the console.");
            }
            case "create" -> {
                if (STAFF.contains(id)) {
                    Msg.err(by, "A menu can't have that name.");
                    return;
                }
                if (args.length < 4) Msg.info(by, "Usage: /menu create <name> <rows 1-6> <title>. For example: /menu create server 3 &8Server menu");
                else edited(by, editing.change(by, id, true, "created", s -> {
                    s.set("title", Lookup.rest(args, 3));
                    s.set("rows", args[2]);
                }), true);
            }
            case "title", "permission" -> {
                if (text.isEmpty()) Msg.info(by, "Usage: /menu " + sub + " " + (id.isEmpty() ? "<name>" : id) + " <" + sub + (sub.equals("title") ? ">" : " or none>"));
                else edited(by, editing.change(by, id, false, sub + " " + text, s -> s.set(sub, text.equals("none") ? null : text)), false);
            }
            case "rows" -> edited(by, editing.change(by, id, false, "rows " + text, s -> s.set("rows", text)), false);
            case "template" -> edited(by, editing.template(by, "menu", args), true);
            case "copy" -> edited(by, editing.copy(by, id, text.toLowerCase(Locale.ROOT)), true);
            case "delete" -> {
                MenuDef old = file.get(id);
                if (editing.delete(by, id) && old != null) for (int slot : old.items().keySet()) db.async(() -> store.forget("menu:" + id + "/" + slot));
            }
            case "edit" -> {
                if (!(by instanceof Player p) || file.get(id) == null) Msg.err(by, file.get(id) == null ? "Name a menu: /menu edit <name>" : "Only players can use the editor. /menu item changes slots by typing.");
                else MenuManager.open(p, editPage(id, 0));
            }
            case "item" -> item(by, id, args);
            default -> {
                Msg.info(by, "/menu create <name> <rows> <title>, edit <name>, title|rows|permission <name> <value>, template, copy <name> <new>, delete <name>, reload.");
                Msg.info(by, "/menu item <name> <slot> <" + String.join("|", OPTIONS) + "> <value>. lore, do and if take add <line>, insert <n> <line>, remove <n> or move <n> <to>; icon takes an item name or hand.");
                Msg.info(by, "Slots count from 1 at the top left. /automation help do lists the steps an item can do.");
            }
        }
    }

    private void edited(CommandSender to, MenuDef m, boolean open) {
        if (m == null) return;
        Msg.ok(to, "Saved the menu " + m.id() + ". Players open it with /menu " + m.id() + (m.permission().isEmpty() ? "." : " and need " + m.permission() + "."));
        if (open && to instanceof Player p) MenuManager.open(p, editPage(m.id(), 0));
    }

    private void item(CommandSender by, String id, String[] args) {
        String slot = args.length > 2 ? args[2] : "";
        String key = args.length > 3 ? args[3].toLowerCase(Locale.ROOT) : "";
        String text = Lookup.rest(args, 4);
        if (!slot.matches("\\d{1,2}") || !OPTIONS.contains(key) || text.isEmpty() && !key.equals("clear")) {
            Msg.info(by, "Usage: /menu item <name> <slot> <" + String.join("|", OPTIONS) + "> <value>");
            return;
        }
        MenuDef m = changeItem(by, id, Integer.parseInt(slot), key, text);
        if (m == null) return;
        Msg.ok(by, "Slot " + slot + ": " + key + (text.isEmpty() ? "" : " " + text) + ".");
        Item i = m.items().get(Integer.parseInt(slot));
        String warning = i == null || !m.permission().isEmpty() ? null : PlayerScripts.warning(i.steps(), i.cooldown(), i.once());
        if (warning != null) Msg.info(by, warning);
        if (by instanceof Player p && !key.equals("clear") && !key.equals("move")) MenuManager.open(p, slotPage(id, Integer.parseInt(slot)));
    }

    /** One change to one slot. Null when it was refused. */
    private MenuDef changeItem(CommandSender by, String id, int slot, String key, String text) {
        MenuDef changed = editing.change(by, id, false, "slot " + slot + " " + key + " " + text, s -> {
            ConfigurationSection items = s.getConfigurationSection("items");
            if (items == null) items = s.createSection("items");
            String at = String.valueOf(slot);
            if (key.equals("clear")) {
                items.set(at, null);
                return;
            }
            if (key.equals("move")) {
                if (!text.matches("\\d{1,2}") || !items.contains(at) || items.contains(text)) throw new IllegalArgumentException("choose an empty slot for it");
                Map<String, Object> values = items.getConfigurationSection(at).getValues(true);
                CustomFile.fill(items.createSection(text), values);
                items.set(at, null);
                return;
            }
            ConfigurationSection i = items.getConfigurationSection(at);
            if (i == null) i = items.createSection(at);
            switch (key) {
                case "lore", "do", "if" -> Fields.edit(i, key, text.split(" "));
                case "icon" -> {
                    String icon = text;
                    if (text.equalsIgnoreCase("hand")) {
                        if (!(by instanceof Player p) || p.getInventory().getItemInMainHand().getType().isAir()) throw new IllegalArgumentException("hold the item in your hand first");
                        icon = p.getInventory().getItemInMainHand().getType().name();
                    }
                    i.set("icon", icon.toUpperCase(Locale.ROOT));
                }
                case "once", "close" -> {
                    if (!text.equals("yes") && !text.equals("no")) throw new IllegalArgumentException("write yes or no");
                    i.set(key, text.equals("yes"));
                }
                default -> i.set(key, text.equals("none") ? null : text);
            }
        });
        // Who already had it goes with the item.
        String source = "menu:" + id + "/";
        if (changed != null && key.equals("move")) db.async(() -> store.move(source + slot, source + text));
        if (changed != null && key.equals("clear")) db.async(() -> store.forget(source + slot));
        return changed;
    }

    // ---- the editor

    /** The menu as it is, where a click opens a slot. {@code moving} is a slot that waits for its new place, or 0. */
    private MenuManager.Page editPage(String id, int moving) {
        return player -> {
            MenuDef def = file.get(id);
            if (def == null) return null;
            // As big as it can be, so the buttons for Back and Close never cover a slot that is being edited.
            MenuManager.Menu m = new MenuManager.Menu(moving > 0 ? "Choose the new place" : "Edit: " + id, Math.min(6, def.rows() + 1));
            for (int slot = 1; slot <= def.rows() * 9; slot++) {
                Item i = def.items().get(slot);
                int at = slot;
                m.set(slot - 1, i == null ? Items.make(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "§7Slot " + slot, moving > 0 ? "§eMove it here" : "§eClick to put something here")
                        : icon(i, Map.of("player", "{player}"), List.of("§8Slot " + slot, "§8" + i.steps().size() + " steps")), e -> {
                    if (!(e.getWhoClicked() instanceof Player p) || !p.hasPermission(ADMIN)) return;
                    if (moving == 0) {
                        MenuManager.push(p, slotPage(id, at));
                        return;
                    }
                    changeItem(p, id, moving, "move", String.valueOf(at));
                    MenuManager.open(p, editPage(id, 0));
                });
            }
            return m;
        };
    }

    private void button(MenuManager.Menu m, int slot, Material icon, String name, String about, Consumer<Player> click) {
        m.set(slot, Items.make(icon, 1, name, LoreWrap.wrap("§7" + about, 40)), e -> {
            if (e.getWhoClicked() instanceof Player p && p.hasPermission(ADMIN)) click.accept(p);
        });
    }

    private MenuManager.Page slotPage(String id, int slot) {
        return player -> {
            MenuDef def = file.get(id);
            if (def == null) return null;
            Item i = def.items().get(slot);
            String base = "/menu item " + id + " " + slot + " ";
            MenuManager.Menu m = new MenuManager.Menu("Slot " + slot + " of " + id, 5);
            m.set(4, i == null ? Items.make(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "§7Empty") : icon(i, Map.of("player", "{player}"), List.of()), null);
            button(m, 9, Material.ITEM_FRAME, "§fIcon", "Uses the item in your hand", p -> {
                changeItem(p, id, slot, "icon", "hand");
                MenuManager.refresh(p);
            });
            button(m, 10, Material.NAME_TAG, "§fName", "Click, then type it", p -> type(p, "Click here, then type the name", base + "name " + (i == null ? "" : i.name().strip())));
            button(m, 11, Material.WRITABLE_BOOK, "§fAdd text", "Lines under the name", p -> type(p, "Click here, then type a line", base + "lore add "));
            button(m, 13, Material.LIME_STAINED_GLASS_PANE, "§aAdd a step", "What a click does", p -> {
                type(p, "Click here, then type what a click does", base + "do add ");
                Editing.hint(p, "See what you can write", "/automation help do");
            });
            if (i == null) return m;
            button(m, 14, Material.OAK_DOOR, "§fCloses the menu: " + (i.close() ? "§ayes" : "§cno"), "Click to change", p -> {
                changeItem(p, id, slot, "close", i.close() ? "no" : "yes");
                MenuManager.refresh(p);
            });
            button(m, 15, Material.CLOCK, "§fLimit: " + (i.once() ? "once per player" : i.cooldown() > 0 ? com.mcserver.discordbot.game.util.Durations.format(i.cooldown()) : "none"), "Click, then type a time", p -> {
                type(p, "Click here, then type how long a player waits, like 1h", base + "cooldown ");
                Editing.hint(p, "Only once per player", base + "once yes");
            });
            button(m, 16, Material.ENDER_PEARL, "§fMove", "Click, then choose an empty slot", p -> MenuManager.push(p, editPage(id, slot)));
            button(m, 17, Material.LAVA_BUCKET, "§cEmpty this slot", "Shift + right click", p -> { });
            m.set(17, m.getInventory().getItem(17), e -> {
                if (!(e.getWhoClicked() instanceof Player p) || !p.hasPermission(ADMIN) || !e.isShiftClick() || !e.isRightClick()) return;
                if (changeItem(p, id, slot, "clear", "") != null) MenuManager.open(p, editPage(id, 0));
            });
            for (int n = 1; n <= i.steps().size() && n <= 18; n++) {
                String line = i.steps().get(n - 1).raw();
                List<String> lore = new ArrayList<>(LoreWrap.wrap("§f" + line, 40));
                lore.add("§eShift + right click to remove it");
                int at = n;
                m.set(17 + n, Items.make(Material.PAPER, n, "§bStep " + n, lore), e -> {
                    if (!(e.getWhoClicked() instanceof Player p) || !p.hasPermission(ADMIN) || !e.isShiftClick() || !e.isRightClick()) return;
                    Item now = file.get(id) == null ? null : file.get(id).items().get(slot);
                    if (i.equals(now)) changeItem(p, id, slot, "do", "remove " + at);
                    MenuManager.refresh(p);
                });
            }
            return m;
        };
    }

    private void type(Player p, String text, String command) {
        MenuManager.close(p);
        Editing.hint(p, text, command);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        boolean admin = sender.hasPermission(ADMIN);
        if (args.length == 1) {
            List<String> out = new ArrayList<>(file.all().values().stream().filter(m -> !(sender instanceof Player p) || may(p, m)).map(MenuDef::id).toList());
            if (admin) out.addAll(STAFF);
            return Lookup.matching(out, args);
        }
        if (!admin) return List.of();
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) return sub.equals("template") ? Lookup.matching(templates.list("menus").keySet(), args) : sub.equals("create") ? List.of() : Lookup.matching(file.all().keySet(), args);
        if (!sub.equals("item")) return List.of();
        if (args.length == 4) return Lookup.matching(OPTIONS, args);
        if (args.length == 5) {
            return Lookup.matching(switch (args[3]) {
                case "do", "if", "lore" -> List.of("add", "insert", "remove", "move");
                case "once", "close" -> List.of("yes", "no");
                case "icon" -> List.of("hand");
                default -> List.of();
            }, args);
        }
        if (args.length == 6 && args[4].equals("add")) return Lookup.matching(args[3].equals("do") ? AutomationCommand.dos() : args[3].equals("if") ? AutomationCommand.ifs() : Arrays.asList(), args);
        return List.of();
    }
}
