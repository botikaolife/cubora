package com.mcserver.discordbot.game.hook;

import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.economy.EconomyService;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.settings.ModuleManager;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.plugin.Plugin;

import java.util.List;

/** Builds the hooks and shows them with {@code /integrations}. */
public final class HooksWiring implements CommandExecutor, TabCompleter {

    /** One line about a hook. {@code found} is the other plugin with its version, or null. */
    public record State(String id, String title, boolean on, String found, boolean connected, String problem) { }

    private final List<Hook> hooks;
    private final VaultHook vault;
    private final ModuleManager modules;

    public HooksWiring(Plugin plugin, SettingsService settings, ModuleManager modules, GameConfig config, EconomyService economy, PlayerDirectory directory, Outside outside, PlayerFacts facts) {
        this.modules = modules;
        this.vault = new VaultHook(plugin, economy, config, settings, directory);
        this.hooks = List.of(vault, new PlaceholdersHook(plugin, outside, settings, facts), new LuckPermsHook(plugin, outside, settings),
                new BedrockHook(plugin, outside, () -> settings.getBoolean("bedrock.typed-answers")), new WorldEditHook(plugin, outside), new RegionsHook(plugin, outside, settings));
        for (Hook h : hooks) modules.bind(h.id, h);
    }

    public List<State> states() {
        return hooks.stream().map(h -> {
            Plugin p = h.present();
            return new State(h.id, h.title, modules.isRunning(h.id), p == null ? null : Hook.label(p), h.connected(), h.problem());
        }).toList();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("minecord.admin")) {
            Msg.err(sender, "You don't have permission.");
            return true;
        }
        Msg.info(sender, "Other plugins that Minecord works with:");
        for (State s : states()) {
            if (s.found() == null) Msg.raw(sender, "§8- §7" + s.title() + ": not on this server" + (s.on() ? " (waiting for it)" : ""));
            else if (!s.on()) Msg.raw(sender, "§8- §e" + s.found() + ": found, switched off. /settings set " + s.id() + ".enabled on");
            else if (s.connected()) Msg.raw(sender, "§8- §a" + s.found() + ": connected");
            else Msg.raw(sender, "§8- §c" + (s.problem() == null ? s.found() + ": it is not running" : s.problem()));
        }
        String first = vault.connected() ? vault.inUse() : null;
        if (first != null) Msg.info(sender, "Other plugins use the money of " + first + " now. /settings set vault.prefer on puts Minecord first, after /settings set vault.enabled off and on.");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return Lookup.matching(List.of(), args);
    }
}
