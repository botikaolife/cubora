package com.mcserver.discordbot.game.mode;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.util.Confirm;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.game.util.Toggles;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The {@code hardcore} module: every death costs a life and the last one eliminates the player (spectator, or no
 * entry). Lives can come back with time, be given by another player or be set by staff.
 */
public final class HardcoreModule extends LifeModule {

    public static final String ADMIN = "minecord.lives.admin";

    private final Confirm confirm = new Confirm();

    public HardcoreModule(Plugin plugin, Database db, SettingsService settings, LifeStore store, EliminationGuard guard, PlayerDirectory directory, AuditLog audit) {
        super("hardcore", LifeStore.Mode.LIVES, plugin, db, settings, store, guard, directory, audit);
    }

    @Override
    LifeStore.Rules rules() {
        return new LifeStore.Rules(number("lives"), number("lives"), floor(), number("regen-hours") * 3600L);
    }

    @Override
    String text(int amount) {
        return amount + (amount == 1 ? " life" : " lives");
    }

    @Override
    void show(Player player, LifeStore.Entry entry) { }

    @Override
    void hide(Player player) { }

    @Override
    public void stop() {
        super.stop();
        confirm.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        if (guard.isOut(victim) || (on("pvp-only") && (killer == null || killer == victim))) return;
        UUID uuid = victim.getUniqueId();
        String name = victim.getName();
        String by = killer == null || killer == victim ? "" : killer.getName();
        LifeStore.Rules rules = rules();
        String season = season();
        Tasks.db(plugin, db, () -> store.lose(LifeStore.Mode.LIVES, season, uuid, name, 1, by, "DEATH", rules, now()), e -> {
            if (e == null) return;
            Player v = Bukkit.getPlayer(uuid);
            if (v != null) {
                Msg.err(v, e.out() ? "That was your last life." : "You lost a life. You have " + text(e.amount()) + " left.");
                apply(v, e);
            }
            if (e.out()) announce("§c" + name + " lost their last life" + (by.isEmpty() ? "" : " to " + by) + ".");
        });
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "" -> {
                if (sender instanceof Player p) showOne(sender, p.getName());
                else usage(sender);
            }
            case "top" -> list(sender, false);
            case "eliminated" -> list(sender, true);
            case "give" -> {
                if (args.length == 2) give(sender, args[1]);
                else usage(sender);
            }
            case "set", "season" -> {
                if (!sender.hasPermission(ADMIN)) Msg.err(sender, "You don't have permission.");
                else if (sub.equals("set")) set(sender, args);
                else season(sender, Lookup.rest(args, 1), confirm);
            }
            case "help" -> usage(sender);
            default -> showOne(sender, args[0]);
        }
        return true;
    }

    private void give(CommandSender sender, String targetName) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "From the console use /lives set <player> <amount>.");
            return;
        }
        if (!Toggles.on(settings, sender, "hardcore.give", "Giving lives")) return;
        if (!sender.hasPermission("minecord.lives.give")) {
            Msg.err(sender, "You don't have permission.");
            return;
        }
        if (guard.isOut(player)) {
            Msg.err(sender, "You are out yourself.");
            return;
        }
        LifeStore.Rules rules = rules();
        String season = season();
        UUID uuid = player.getUniqueId();
        Lookup.player(plugin, db, directory, sender, targetName, who -> {
            if (!confirm.check(uuid, "give " + who.uuid())) {
                Msg.info(sender, "This gives one of your lives to " + who.name() + ". Type it again within 30 seconds to confirm.");
                return;
            }
            Tasks.db(plugin, db, () -> store.transfer(LifeStore.Mode.LIVES, season, uuid, player.getName(), who.uuid(), 1, 1, false, "GIVE", rules, now()), r -> {
                if (r == null) Msg.err(sender, "Could not do that (database error). Nothing changed.");
                else if (r.status() == LifeStore.Status.NOT_ENOUGH) Msg.err(sender, "You need to keep your last life.");
                else if (r.status() == LifeStore.Status.FULL) Msg.err(sender, who.name() + " already has all their lives.");
                else if (!r.ok()) Msg.err(sender, "You can't give a life to " + who.name() + ".");
                else {
                    Player other = Bukkit.getPlayer(who.uuid());
                    if (other != null) {
                        apply(other, r.target());
                        Msg.ok(other, player.getName() + " gave you a life. You have " + text(r.target().amount()) + ".");
                    }
                    Msg.ok(sender, "You gave " + who.name() + " a life. You have " + text(r.actor().amount()) + " left.");
                    if (r.target().amount() == 1) announce("§a" + player.getName() + " brought " + who.name() + " back.");
                }
            });
        });
    }

    private static void usage(CommandSender sender) {
        Msg.info(sender, "/lives [player] | top | eliminated | give <player>" + (sender.hasPermission(ADMIN) ? " | set <player> <amount> | season <name>" : ""));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            out.addAll(List.of("top", "eliminated", "give"));
            if (sender.hasPermission(ADMIN)) out.addAll(List.of("set", "season"));
            out.addAll(Lookup.onlineNames());
        } else if (args.length == 2 && (args[0].equalsIgnoreCase("set") || args[0].equalsIgnoreCase("give"))) out.addAll(Lookup.onlineNames());
        return matching(out, args);
    }
}
