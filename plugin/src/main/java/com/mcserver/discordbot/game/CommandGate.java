package com.mcserver.discordbot.game;

import com.mcserver.discordbot.game.settings.SettingsMenus;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.CommandOwners;
import com.mcserver.discordbot.settings.ModuleManager;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandSendEvent;
import org.bukkit.plugin.Plugin;

import java.util.List;

/**
 * Applies {@link CommandOwners} to real commands. A command whose module is not running:
 * <ul>
 *   <li>never reaches the module's executor (one consistent message instead),</li>
 *   <li>offers no tab completions, and</li>
 *   <li>is removed from each player's client command list, so it does not show in chat suggestions.</li>
 * </ul>
 * When a module starts or stops, online players' command lists are refreshed on the main thread.
 */
public final class CommandGate implements Listener {

    /**
     * Staff commands that are needed now and then: left out of the suggestions so that the everyday ones can be found.
     * They work as before when typed, and the launcher has them as pages and buttons.
     */
    static final java.util.Set<String> RARE = java.util.Set.of("announcements", "audit", "automation", "backup", "bundle", "customcommand",
            "datamove", "datarequests", "ecolog", "health", "integrations", "joinguard", "kitreset", "messages", "cubora", "profiles",
            "protection", "security", "settings", "setup", "wlrequests", "worldrules");

    private volatile java.util.function.BooleanSupplier shortList = () -> false;

    public void shortList(java.util.function.BooleanSupplier shortList) {
        this.shortList = shortList;
    }

    private final Plugin plugin;
    private final CommandOwners owners;
    private final ModuleManager modules;
    private volatile java.util.function.BiPredicate<String, String> offInWorld = (world, module) -> false;
    private volatile PlayerRule playerRule = (player, command, module) -> null;

    /** Why a player may not use a command right now, or null. {@code module} is null for always-on commands. */
    @FunctionalInterface
    public interface PlayerRule {
        String refusal(Player player, String command, String module);
    }

    public void playerRule(PlayerRule rule) {
        this.playerRule = rule;
    }

    /** Per-world overrides: {@code (world, moduleId) -> true} refuses that module's commands to players in that world. */
    public void worldRules(java.util.function.BiPredicate<String, String> rule) {
        this.offInWorld = rule == null ? (w, m) -> false : rule;
    }

    public CommandGate(Plugin plugin, CommandOwners owners, ModuleManager modules) {
        this.plugin = plugin;
        this.owners = owners;
        this.modules = modules;
        modules.onStateChange((id, state) -> refreshPlayers());
    }

    /** Attaches {@code executor} to {@code command}; if {@code moduleId} is non-null, the module gates it. */
    public void attach(PluginCommand command, String moduleId, CommandExecutor executor) {
        if (moduleId != null) {
            owners.own(command.getName(), moduleId);
            for (String alias : command.getAliases()) owners.own(alias, moduleId);
        }
        Gated gated = new Gated(executor);
        command.setExecutor(gated);
        command.setTabCompleter(gated);
    }

    /**
     * One command that two modules answer: {@code module} normally, {@code other} when {@code wantsOther} says so, or
     * when the first is off for this sender and they may use the other. Each side keeps its own rules.
     */
    public void share(PluginCommand command, String module, String permission, CommandExecutor executor,
                      String other, String otherPermission, CommandExecutor otherExecutor, java.util.function.Predicate<String[]> wantsOther) {
        command.setExecutor((sender, cmd, label, args) -> {
            boolean useOther = wantsOther.test(args)
                    || sender.hasPermission(otherPermission) && !available(sender, module) && available(sender, other);
            if (!sender.hasPermission(useOther ? otherPermission : permission)) {
                Msg.err(sender, "You don't have permission.");
                return true;
            }
            return run(sender, cmd, label, args, useOther ? other : module, useOther ? otherExecutor : executor);
        });
        command.setTabCompleter((sender, cmd, alias, args) ->
                sender.hasPermission(otherPermission) && available(sender, other) && otherExecutor instanceof TabCompleter completer
                        ? completer.onTabComplete(sender, cmd, alias, args) : List.of());
    }

    private boolean available(CommandSender sender, String module) {
        return modules.state(module) == ModuleManager.State.RUNNING
                && !(sender instanceof Player player && offInWorld.test(player.getWorld().getName(), module));
    }

    private boolean run(CommandSender sender, Command command, String label, String[] args, String moduleId, CommandExecutor delegate) {
        String refusal = null;
        if (moduleId != null && modules.state(moduleId) != ModuleManager.State.RUNNING) {
            refusal = owners.refusalFor(moduleId, modules.state(moduleId), sender.hasPermission(SettingsMenus.PERMISSION));
        }
        if (refusal == null && sender instanceof Player player) refusal = playerRule.refusal(player, command.getName(), moduleId);
        if (refusal != null) {
            Msg.err(sender, refusal);
            return true;
        }
        if (moduleId != null && sender instanceof Player player && offInWorld.test(player.getWorld().getName(), moduleId)) {
            Msg.err(sender, "That is turned off in this world.");
            return true;
        }
        return delegate.onCommand(sender, command, label, args);
    }

    @EventHandler
    public void onCommandSend(PlayerCommandSendEvent event) {
        event.getCommands().removeAll(owners.hidden(event.getCommands(), modules::state));
        // Every command is also known as cubora:<name>. Suggesting both doubles the list for nothing.
        String own = plugin.getName().toLowerCase(java.util.Locale.ROOT) + ":";
        event.getCommands().removeIf(name -> name.startsWith(own));
        if (shortList.getAsBoolean()) event.getCommands().removeAll(RARE);
    }

    private void refreshPlayers() {
        if (!plugin.isEnabled()) return; // shutting down: no tasks may be scheduled, and nobody needs a refresh
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) player.updateCommands();
        });
    }

    private final class Gated implements CommandExecutor, TabCompleter {
        private final CommandExecutor delegate;

        Gated(CommandExecutor delegate) {
            this.delegate = delegate;
        }

        @Override
        public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            // Minecraft has a /team of its own. The console, command blocks and its subcommands still reach it.
            if (command.getName().equals("team") && VanillaTeam.meant(sender instanceof Player, sender.hasPermission("minecraft.command.team"), args)) {
                return Bukkit.dispatchCommand(sender, "minecraft:team" + (args.length == 0 ? "" : " " + String.join(" ", args)));
            }
            return run(sender, command, label, args, owners.owner(command.getName()), delegate);
        }

        @Override
        public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
            if (owners.owner(command.getName()) != null && !owners.allowed(command.getName(), modules::state)) return List.of();
            return delegate instanceof TabCompleter completer ? completer.onTabComplete(sender, command, alias, args) : null;
        }
    }
}
