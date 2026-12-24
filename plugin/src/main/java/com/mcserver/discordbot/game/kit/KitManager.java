package com.mcserver.discordbot.game.kit;

import com.mcserver.discordbot.game.rank.RankManager;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.function.Function;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

/**
 * Loads kit definitions from {@code plugins/Minecord/kits.yml}. A kit with anything unreadable in it (name, cooldown,
 * price, an item) is skipped as a whole with a console warning: a half-read kit would hand out less than it advertises,
 * or sell it for the wrong price. A kit's optional {@code rank:} must name a rank that {@code ranks.yml} defines, so
 * the ranks are read first on start and on {@code /minecord reload}.
 */
public final class KitManager {

    public record Kit(String id, String displayName, Material icon, long cooldownSeconds, boolean giveOnFirstJoin,
                      boolean permissionRequired, double price, List<ItemStack> items, List<String> commands,
                      String rank) {
        public String permission() {
            return "minecord.kit." + id.toLowerCase(Locale.ROOT);
        }
    }

    private final Plugin plugin;
    private final RankManager ranks;
    private volatile Map<String, Kit> kits = Map.of();

    /** {@code ranks} must be loaded before {@link #reload()}: a kit's {@code rank:} is checked against it. */
    public KitManager(Plugin plugin, RankManager ranks) {
        this.plugin = plugin;
        this.ranks = ranks;
    }

    /**
     * Reads kits.yml. Returns false, and keeps the kits already loaded, when the file cannot be read at all (a YAML
     * syntax error): a typo must not wipe every kit from a running server.
     */
    public boolean reload() {
        File file = new File(plugin.getDataFolder(), "kits.yml");
        if (!file.exists()) plugin.saveResource("kits.yml", false);
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file);
        } catch (IOException | InvalidConfigurationException e) {
            plugin.getLogger().warning("kits.yml could not be read (" + e.getMessage() + "). Keeping the "
                    + kits.size() + " kit(s) that were already loaded.");
            return false;
        }
        Map<String, Kit> loaded = new LinkedHashMap<>();
        ConfigurationSection root = yaml.getConfigurationSection("kits");
        if (root != null) {
            for (String id : root.getKeys(false)) {
                ConfigurationSection section = root.getConfigurationSection(id);
                if (section == null) continue;
                String key = id.toLowerCase(Locale.ROOT);
                try {
                    if (loaded.containsKey(key)) throw new IllegalArgumentException("another kit already uses this name (names ignore case)");
                    loaded.put(key, parse(id, section));
                } catch (IllegalArgumentException e) {
                    plugin.getLogger().warning("kits.yml: kit '" + id + "' skipped - " + e.getMessage());
                }
            }
        }
        kits = loaded;
        plugin.getLogger().info("Loaded " + loaded.size() + " kit(s).");
        return true;
    }

    public Kit get(String id) {
        return id == null ? null : kits.get(id.toLowerCase(Locale.ROOT));
    }

    public List<Kit> all() {
        return new ArrayList<>(kits.values());
    }

    private Kit parse(String id, ConfigurationSection s) {
        KitSpec.checkId(id);
        long cooldown = KitSpec.cooldown(s.get("cooldown"));
        double price = KitSpec.price(s.get("price"));
        Material icon = Material.matchMaterial(s.getString("icon", "CHEST"));
        if (icon == null || !icon.isItem()) icon = Material.CHEST;

        List<ItemStack> items = new ArrayList<>();
        for (Object raw : s.getList("items", List.of())) {
            try {
                items.add(parseItem(id, raw));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("item '" + raw + "': " + e.getMessage());
            }
        }
        String rank = KitSpec.rank(s.get("rank"), ranks.all());
        List<String> commands = KitSpec.cleanCommands(s.getStringList("commands"));
        if (items.isEmpty() && commands.isEmpty()) throw new IllegalArgumentException("it has no items and no commands");
        return new Kit(id, s.getString("display-name", id), icon, cooldown, s.getBoolean("give-on-first-join", false),
                s.getBoolean("permission-required", true), price, items, commands, rank);
    }

    /** Either "DIAMOND_SWORD 1" or a map with material / amount / name / lore / enchants / unbreakable. Throws with the reason. */
    private ItemStack parseItem(String kitId, Object raw) {
        if (raw instanceof String text) {
            KitSpec.ItemLine line = KitSpec.itemLine(text);
            return stack(kitId, material(line.material()), line.amount());
        }
        if (raw instanceof Map<?, ?> map) {
            if (map.get("data") != null) return saved(String.valueOf(map.get("data")));
            if (map.get("material") == null) throw new IllegalArgumentException("missing 'material'");
            Material m = material(String.valueOf(map.get("material")));
            ItemStack item = stack(kitId, m, KitSpec.amount(map.get("amount")));
            ItemMeta meta = item.getItemMeta();
            if (meta == null) return item;
            Object name = map.get("name");
            if (name != null) meta.displayName(legacy(String.valueOf(name)));
            if (map.get("lore") instanceof List<?> lore) {
                List<Component> lines = new ArrayList<>();
                for (Object line : lore) lines.add(legacy(String.valueOf(line)));
                meta.lore(lines);
            }
            if (map.get("enchants") instanceof Map<?, ?> enchants) {
                for (Map.Entry<?, ?> e : enchants.entrySet()) {
                    String key = String.valueOf(e.getKey()).toLowerCase(Locale.ROOT);
                    Enchantment ench = Enchantment.getByKey(NamespacedKey.minecraft(key));
                    if (ench == null) throw new IllegalArgumentException("unknown enchantment '" + e.getKey() + "'");
                    if (!(e.getValue() instanceof Number level) || level.intValue() < 1) {
                        throw new IllegalArgumentException("enchantment '" + e.getKey() + "' needs a level of 1 or more");
                    }
                    meta.addEnchant(ench, level.intValue(), true);
                }
            }
            if (Boolean.TRUE.equals(map.get("unbreakable"))) meta.setUnbreakable(true);
            item.setItemMeta(meta);
            return item;
        }
        throw new IllegalArgumentException("write it as \"MATERIAL amount\" or as a map with 'material'");
    }

    /** An item as /kit set wrote it: everything about it, as the server itself stores it. */
    private static ItemStack saved(String data) {
        try {
            return ItemStack.deserializeBytes(Base64.getDecoder().decode(data));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("its saved data can't be read on this Minecraft version");
        }
    }

    /** How an item is written to kits.yml: one line when there is nothing special about it. */
    public static Object written(ItemStack item) {
        if (!item.hasItemMeta() && item.getAmount() <= item.getMaxStackSize()) return item.getType().name() + " " + item.getAmount();
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("material", item.getType().name());
        map.put("amount", item.getAmount());
        map.put("data", Base64.getEncoder().encodeToString(item.serializeAsBytes()));
        return map;
    }

    /**
     * Changes one kit in kits.yml and reads the file again. A kit that is not there yet is made: {@code starter} is
     * given once to every new player, any other kit can be claimed once by those with its permission.
     *
     * @param change gets the kit's section; returns why nothing should be saved, or null
     * @return what went wrong, or null
     */
    public String edit(String id, Function<ConfigurationSection, String> change) {
        KitSpec.checkId(id);
        File file = new File(plugin.getDataFolder(), "kits.yml");
        if (!file.exists()) plugin.saveResource("kits.yml", false);
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file);
        } catch (IOException | InvalidConfigurationException e) {
            return "kits.yml has a mistake in it, so nothing was changed. See the console after /minecord reload.";
        }
        ConfigurationSection root = yaml.getConfigurationSection("kits");
        if (root == null) root = yaml.createSection("kits");
        String key = id;
        for (String known : root.getKeys(false)) if (known.equalsIgnoreCase(id)) key = known;
        ConfigurationSection section = root.getConfigurationSection(key);
        if (section == null) {
            boolean starter = key.equalsIgnoreCase("starter");
            section = root.createSection(key);
            section.set("cooldown", "once");
            section.set("permission-required", !starter);
            section.set("give-on-first-join", starter);
        }
        String no = change.apply(section);
        if (no != null) return no;
        try {
            yaml.save(file);
        } catch (IOException e) {
            return "kits.yml could not be saved: " + e.getMessage();
        }
        reload();
        return get(key) == null ? "Saved, but the kit can't be loaded. See the console." : null;
    }

    private static Material material(String name) {
        Material m = Material.matchMaterial(name);
        if (m == null || !m.isItem()) throw new IllegalArgumentException("'" + name + "' is not an item");
        return m;
    }

    /** One stack; an amount above the stack size is cut down (with a warning) because a single entry is one stack. */
    private ItemStack stack(String kitId, Material m, int amount) {
        int max = m.getMaxStackSize();
        if (amount > max) {
            plugin.getLogger().warning("kits.yml: kit '" + kitId + "' asks for " + amount + " " + m.name()
                    + "; one entry is one stack, so it gives " + max + ". List the item twice for more.");
        }
        return new ItemStack(m, Math.min(max, amount));
    }

    private static Component legacy(String text) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(text).decoration(TextDecoration.ITALIC, false);
    }
}
