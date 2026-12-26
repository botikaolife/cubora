package com.mcserver.discordbot.game.mainrules;

import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.group.Clickable;
import com.mcserver.discordbot.game.mode.ModeWorlds;
import com.mcserver.discordbot.game.mode.SideGuard;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.worlds.WorldsModule;
import com.mcserver.discordbot.settings.ModuleManager;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The {@code mainrules} module: the choices every group argues about, easy to find. Keep inventory, and whether the
 * Nether and the End are open: {@code /keepinventory}, {@code /nether}, {@code /end}. The settings count for the whole
 * server; with several worlds each can differ, which {@link WorldsModule} stores as rules of the same name. Keeping
 * items is Minecraft's own game rule: the setting follows it when somebody changes it another way. Main thread only.
 */
public final class MainRulesModule implements Listener, CommandExecutor, TabCompleter {

    public static final String ID = "mainrules";
    private static final String CHANGE = "cubora.mainrules.change";
    private static final long ASK_AFTER_TICKS = 25 * 20;

    public enum Rule {
        KEEP_INVENTORY("Keep inventory", "Keep inventory is on: you keep your items and XP when you die.", "Keep inventory is off: you drop your items when you die."),
        NETHER("The Nether", "The Nether is open.", "The Nether is closed."),
        END("The End", "The End is open.", "The End is closed.");

        public final String label;
        private final String on;
        private final String off;

        Rule(String label, String on, String off) {
            this.label = label;
            this.on = on;
            this.off = off;
        }

        /** The same name as the rule of a world. */
        public String id() {
            return name().toLowerCase(Locale.ROOT).replace('_', '-');
        }

        String key() {
            return ID + "." + id();
        }

        String command() {
            return "/" + id().replace("-", "");
        }

        public String text(boolean is) {
            return is ? on : off;
        }

        public static Rule find(String id) {
            for (Rule r : values()) if (r.id().equals(id) || r.command().equals("/" + id)) return r;
            return null;
        }
    }

    private final Plugin plugin;
    private final SettingsService settings;
    private final ModuleManager modules;
    private final WorldsModule worlds;
    private final AuditLog audit;
    private final SideGuard guard;
    private final NamespacedKey asked;
    private BukkitTask clock;
    /** What the keep inventory setting said when it was last carried out. */
    private boolean kept;

    public MainRulesModule(Plugin plugin, SettingsService settings, ModuleManager modules, WorldsModule worlds, AuditLog audit, Predicate<Player> inMatch, Function<Player, Location> out) {
        this.plugin = plugin;
        this.settings = settings;
        this.modules = modules;
        this.worlds = worlds;
        this.audit = audit;
        this.asked = new NamespacedKey(plugin, "keep_inventory_asked");
        this.guard = new SideGuard(plugin, (w, side) -> {
            Rule rule = side == World.Environment.NETHER ? Rule.NETHER : Rule.END;
            return worlds.sideOpen(w, side) ? null : rule.text(false);
        }, inMatch, out);
    }

    public List<Listener> listeners() {
        return List.of(this, guard);
    }

    public void start() {
        boolean now = keeps(first());
        kept = settings.stored(Rule.KEEP_INVENTORY.key()) == null ? now : settings.getBoolean(Rule.KEEP_INVENTORY.key());
        if (kept != now) keepEverywhere(kept);
        clock = Bukkit.getScheduler().runTaskTimer(plugin, this::look, 20, 20);
    }

    public void stop() {
        if (clock != null) clock.cancel();
        clock = null;
    }

    private static World first() {
        return Bukkit.getWorlds().get(0);
    }

    private static boolean keeps(World w) {
        return Boolean.TRUE.equals(w.getGameRuleValue(GameRule.KEEP_INVENTORY));
    }

    /** The setting can change in the launcher, on Discord and in the menu; the game rule with Minecraft's own command. */
    private void look() {
        guard.sweep();
        boolean wanted = settings.getBoolean(Rule.KEEP_INVENTORY.key());
        if (wanted != kept) {
            kept = wanted;
            keepEverywhere(wanted);
            announce(null, Rule.KEEP_INVENTORY, wanted);
        } else if (keeps(first()) != wanted) {
            kept = !wanted;
            settings.set(Rule.KEEP_INVENTORY.key(), String.valueOf(kept), "minecraft");
        }
    }

    /** In every world but the one for Manhunt, which would be no fun with it. */
    private void keepEverywhere(boolean on) {
        List<WorldsModule.View> all = worlds.views();
        for (WorldsModule.View v : all) if (!worlds.isManhunt(v.id())) worlds.change(v.id(), Rule.KEEP_INVENTORY.id(), on ? "on" : "off", ID);
        if (all.isEmpty()) for (World w : Bukkit.getWorlds()) if (!w.getName().equals(ModeWorlds.hub())) w.setGameRule(GameRule.KEEP_INVENTORY, on);
    }

    // ---- for the command and for votes on Discord

    /** @param world the id of a game world, or null for the server as a whole */
    public boolean is(String world, Rule rule) {
        if (world != null) {
            for (WorldsModule.View v : worlds.views()) {
                if (!v.id().equals(world)) continue;
                for (WorldsModule.RuleView r : v.rules()) if (r.id().equals(rule.id())) return r.value().equals("on");
            }
        }
        if (rule == Rule.KEEP_INVENTORY) return keeps(first());
        return modules.state(ID) != ModuleManager.State.RUNNING || settings.getBoolean(rule.key());
    }

    /** Changes a rule and tells the players. The caller checks who may. */
    public ModuleManager.Result set(String world, Rule rule, boolean on, String actor) {
        if (modules.state(ID) != ModuleManager.State.RUNNING) {
            ModuleManager.Result needed = modules.setEnabled(ID, true, actor);
            if (!needed.ok()) return needed;
        }
        first().getPersistentDataContainer().set(asked, PersistentDataType.BYTE, (byte) 1);
        String value = on ? "on" : "off";
        if (world != null && !worlds.views().isEmpty()) {
            ModuleManager.Result done = worlds.change(world, rule.id(), value, actor);
            if (done.ok()) {
                kept = keeps(first());
                if (settings.getBoolean(Rule.KEEP_INVENTORY.key()) != kept) settings.set(Rule.KEEP_INVENTORY.key(), String.valueOf(kept), actor);
                announce(world, rule, on);
            }
            return done;
        }
        settings.set(rule.key(), String.valueOf(on), actor);
        if (rule == Rule.KEEP_INVENTORY) {
            kept = on;
            keepEverywhere(on);
        } else if (on) {
            for (WorldsModule.View v : worlds.views()) if (v.rules().stream().anyMatch(r -> r.id().equals(rule.id()) && r.value().equals("off"))) worlds.change(v.id(), rule.id(), "on", actor);
        }
        audit.record(actor, "mainrules.set", rule.id(), value);
        announce(null, rule, on);
        return new ModuleManager.Result(true, rule.text(on));
    }

    private void announce(String world, Rule rule, boolean on) {
        for (Player p : Bukkit.getOnlinePlayers()) if (world == null || worlds.at(p).equals(world)) Msg.info(p, rule.text(on));
    }

    // ---- asking the owner once

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        UUID who = e.getPlayer().getUniqueId();
        if (!open()) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Player p = Bukkit.getPlayer(who);
            if (p == null || !p.hasPermission(CHANGE) || !open() || com.mcserver.discordbot.game.login.LoginModule.waiting(p)) return;
            first().getPersistentDataContainer().set(asked, PersistentDataType.BYTE, (byte) 1);
            Msg.info(p, "What happens to your things when you die? You can change this at any time with /keepinventory.");
            Clickable.button(p, "Everyone keeps items and XP.", "[Keep inventory]", "/keepinventory on all");
            Clickable.button(p, "Items drop on the ground, as usual.", "[Drop items]", "/keepinventory off all");
        }, ASK_AFTER_TICKS);
    }

    /** Whether nobody chose yet, here or in the launcher. */
    private boolean open() {
        return clock != null && settings.stored(Rule.KEEP_INVENTORY.key()) == null && !keeps(first()) && !first().getPersistentDataContainer().has(asked, PersistentDataType.BYTE);
    }

    // ---- /keepinventory, /nether, /end

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        Rule rule = Rule.find(command.getName().toLowerCase(Locale.ROOT));
        if (rule == null) return true;
        boolean several = worlds.several();
        String here = several && sender instanceof Player p && worlds.ids().contains(worlds.at(p)) ? worlds.at(p) : null;
        String word = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (!word.equals("on") && !word.equals("off")) {
            Msg.info(sender, rule.text(is(here, rule)));
            if (!sender.hasPermission(CHANGE)) return true;
            boolean next = !is(here, rule);
            String button = next ? "[Turn on]" : "[Turn off]";
            if (rule != Rule.KEEP_INVENTORY) button = next ? "[Open]" : "[Close]";
            String line = rule.command() + (next ? " on" : " off");
            if (!(sender instanceof Player p)) Msg.info(sender, rule.command() + " on|off [world|all]");
            else if (here == null) Clickable.button(p, "For the whole server.", button, line + " all");
            else {
                Clickable.button(p, "In this world only.", button, line);
                Clickable.button(p, "In every world.", button, line + " all");
            }
            return true;
        }
        if (!sender.hasPermission(CHANGE)) {
            Msg.err(sender, "You don't have permission.");
            return true;
        }
        String where = args.length < 2 ? here : args[1].equalsIgnoreCase("all") ? null : args[1].toLowerCase(Locale.ROOT);
        if (where != null && !worlds.ids().contains(where)) {
            Msg.err(sender, "There is no world called " + where + ". See /worlds list.");
            return true;
        }
        ModuleManager.Result done = set(where, rule, word.equals("on"), sender.getName());
        if (done.ok()) Msg.ok(sender, done.message());
        else Msg.err(sender, done.message());
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(CHANGE) || args.length > 2) return List.of();
        if (args.length < 2) return Lookup.matching(List.of("on", "off"), args);
        List<String> out = new java.util.ArrayList<>(worlds.views().isEmpty() ? List.of() : worlds.ids());
        out.add("all");
        return Lookup.matching(out, args);
    }
}
