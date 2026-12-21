package com.mcserver.discordbot.game.crates;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.progress.Counters;
import com.mcserver.discordbot.game.progress.Deliveries;
import com.mcserver.discordbot.game.progress.Progression;
import com.mcserver.discordbot.game.progress.RewardSpec;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The {@code crates} module: crate keys are earned (season tiers, other crates) or given by staff, and opened with
 * {@code /crate open <crate>}. {@code /crate odds <crate>} shows every reward's chance before anyone opens one. Keys are
 * not sold by MineCord; a server that sells them must follow the platform rules for paid random items. Opening a crate
 * takes the key and grants the reward in one transaction.
 */
public final class CratesModule implements CommandExecutor, TabCompleter {

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final Progression progression;
    private final Deliveries deliveries;
    private final PlayerDirectory directory;
    private final AuditLog audit;
    private final SecureRandom random = new SecureRandom();
    private final Set<UUID> busy = ConcurrentHashMap.newKeySet();

    public CratesModule(Plugin plugin, Database db, GameConfig config, Progression progression, Deliveries deliveries,
                        PlayerDirectory directory, AuditLog audit) {
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.progression = progression;
        this.deliveries = deliveries;
        this.directory = directory;
        this.audit = audit;
    }

    Map<String, List<CrateCatalog.Entry>> crates() {
        CrateCatalog.Parsed parsed = CrateCatalog.parse(config.strings("crates.rewards"), m -> {
            Material mat = Material.matchMaterial(m);
            return mat != null && mat.isItem() && !mat.isAir();
        });
        return parsed.crates();
    }

    public void start() {
        for (String e : CrateCatalog.parse(config.strings("crates.rewards"), m -> Material.matchMaterial(m) != null).errors()) {
            plugin.getLogger().warning("Crate reward skipped: " + e);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "keys" : args[0].toLowerCase(Locale.ROOT);
        Map<String, List<CrateCatalog.Entry>> crates = crates();
        switch (sub) {
            case "list" -> Msg.info(sender, crates.isEmpty() ? "There are no crates." : "Crates: " + String.join(", ", crates.keySet()) + ". /crate odds <crate>");
            case "odds" -> {
                List<CrateCatalog.Entry> entries = args.length == 2 ? crates.get(args[1].toLowerCase(Locale.ROOT)) : null;
                if (entries == null) {
                    Msg.info(sender, "Usage: /crate odds <" + String.join("|", crates.keySet()) + ">");
                    break;
                }
                sender.sendMessage("§8§m      §r §6" + args[1].toLowerCase(Locale.ROOT) + " crate §8§m      ");
                for (CrateCatalog.Entry e : entries) {
                    sender.sendMessage("§e" + CrateCatalog.percent(entries, e) + "% §f" + e.reward().describe(config.currencySymbol()));
                }
            }
            case "keys" -> keys(sender);
            case "open" -> open(sender, args, crates);
            case "give" -> give(sender, args, crates);
            default -> Msg.info(sender, "Usage: /crate [keys | list | odds <crate> | open <crate> | give <player> <crate> <n>]");
        }
        return true;
    }

    private void keys(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players have keys.");
            return;
        }
        Tasks.db(plugin, db, () -> progression.allKeys(player.getUniqueId()), keys -> {
            if (keys == null || keys.isEmpty()) Msg.info(sender, "You have no crate keys. See /crate list.");
            else for (Progression.KeyCount k : keys) Msg.info(sender, k.crate() + ": " + k.count() + (k.count() == 1 ? " key" : " keys"));
        });
    }

    private void open(CommandSender sender, String[] args, Map<String, List<CrateCatalog.Entry>> crates) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can open crates.");
            return;
        }
        if (!sender.hasPermission("minecord.crates.open")) {
            Msg.err(sender, "You don't have permission to open crates.");
            return;
        }
        String crate = args.length == 2 ? args[1].toLowerCase(Locale.ROOT) : "";
        List<CrateCatalog.Entry> entries = crates.get(crate);
        if (entries == null || entries.isEmpty()) {
            Msg.info(sender, "Usage: /crate open <" + String.join("|", crates.keySet()) + ">");
            return;
        }
        UUID id = player.getUniqueId();
        if (!busy.add(id)) return;
        Tasks.db(plugin, db, () -> {
            CrateCatalog.Entry[] won = new CrateCatalog.Entry[1];
            long now = Instant.now().getEpochSecond();
            db.transaction(() -> {
                if (!progression.useKeyWithin(id, crate)) return;
                won[0] = CrateCatalog.pick(entries, bound -> bound <= 0 ? 0 : Math.floorMod(random.nextLong(), bound));
                progression.grantWithin(id, won[0].reward(), "Crate " + crate, now);
            });
            if (won[0] != null) progression.add(id, Counters.CRATES, 1);
            return won[0] == null ? null : won[0].reward();
        }, (RewardSpec reward) -> {
            busy.remove(id);
            if (reward == null) {
                Msg.err(sender, "You have no " + crate + " key (or the reward could not be given, so the key was kept).");
                return;
            }
            Msg.ok(sender, "You opened a " + crate + " crate: §e" + reward.describe(config.currencySymbol()) + "§a!");
            if (reward.type() == RewardSpec.Type.ITEM && player.isOnline()) deliveries.collect(player, false);
        });
    }

    private void give(CommandSender sender, String[] args, Map<String, List<CrateCatalog.Entry>> crates) {
        if (!sender.hasPermission("minecord.crates.admin")) {
            Msg.err(sender, "You don't have permission.");
            return;
        }
        if (args.length != 4 || !crates.containsKey(args[2].toLowerCase(Locale.ROOT))) {
            Msg.info(sender, "Usage: /crate give <player> <" + String.join("|", crates.keySet()) + "> <count>");
            return;
        }
        long n;
        try {
            n = Long.parseLong(args[3]);
        } catch (NumberFormatException e) {
            n = -1;
        }
        if (n < 1 || n > 1000) {
            Msg.err(sender, "Count must be 1 to 1000.");
            return;
        }
        String crate = args[2].toLowerCase(Locale.ROOT);
        long count = n;
        String actor = sender.getName();
        Player online = Bukkit.getPlayerExact(args[1]);
        Tasks.db(plugin, db, () -> {
            PlayerDirectory.Known who = online != null ? new PlayerDirectory.Known(online.getUniqueId(), online.getName()) : directory.find(args[1]);
            if (who == null) return null;
            db.transaction(() -> progression.addKeysWithin(who.uuid(), crate, count));
            audit.write(actor, "crate.give", who.name(), count + "x " + crate, Instant.now().getEpochSecond());
            progression.tell(who.uuid(), "§a[Crates] You received " + count + " " + crate + (count == 1 ? " key." : " keys.") + " /crate open " + crate);
            return who.name();
        }, name -> {
            if (name == null) Msg.err(sender, "I don't know a player called " + args[1] + ".");
            else Msg.ok(sender, "Gave " + count + " " + crate + " keys to " + name + ".");
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) out.addAll(List.of("keys", "list", "odds", "open", "give"));
        else if (args.length == 2 && !args[0].equalsIgnoreCase("give")) out.addAll(crates().keySet());
        else if (args.length == 2) for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        else if (args.length == 3 && args[0].equalsIgnoreCase("give")) out.addAll(crates().keySet());
        String p = args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(p));
        return out;
    }
}
