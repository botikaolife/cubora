package com.mcserver.discordbot.game.custom;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.custom.ScriptRunner.Job;
import com.mcserver.discordbot.game.custom.ScriptRunner.Target;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Runs the steps a player asked for with a custom command or a menu click: conditions, one turn at a time, and the history. */
final class PlayerScripts {

    /** Steps worth a line in the history; a command that only answers something is not. */
    private static final Set<Step.Kind> LOGGED = Set.of(Step.Kind.REWARD, Step.Kind.BUNDLE, Step.Kind.CONSOLE);

    private final Plugin plugin;
    private final Database db;
    private final AutoStore store;
    final ScriptRunner runner;

    PlayerScripts(Plugin plugin, Database db, AutoStore store, ScriptRunner runner) {
        this.plugin = plugin;
        this.db = db;
        this.store = store;
        this.runner = runner;
    }

    boolean fits(Player p, List<Condition> conditions) {
        return Condition.unmet(conditions, runner.facts(p, runner.zone()), null) == null;
    }

    void run(String owner, String source, String title, Player p, List<Step> steps, long cooldown, boolean once, Map<String, String> values) {
        if (steps.isEmpty()) return;
        if (runner.depth() >= ScriptRunner.MAX_DEPTH) {
            Msg.err(p, "That was stopped, because commands and menus started each other in a loop.");
            return;
        }
        String who = p.getUniqueId().toString();
        String name = p.getName();
        boolean turns = once || cooldown > 0;
        Job job = new Job(owner, source, title, steps, true, List.of(Target.of(p)), values, 0, 0, runner.depth(), o -> {
            boolean logged = !o.ok() && !o.stopped() || steps.stream().anyMatch(s -> LOGGED.contains(s.kind()));
            if (logged) {
                long at = AutomationModule.now();
                String detail = o.ok() ? steps.size() + (steps.size() == 1 ? " step" : " steps") : "step " + o.step() + " of " + steps.size() + ": " + o.error();
                db.async(() -> store.log(source, "", name, o.ok() ? "DONE" : o.stopped() ? "STOPPED" : "FAILED", detail, at));
            }
            if (!o.ok() && turns && o.step() <= 1) db.async(() -> store.release(source, who));
            if (!o.ok() && !o.stopped()) {
                if (p.isOnline()) Msg.err(p, "Something did not work. Staff can see why.");
                plugin.getLogger().warning(source + " failed at step " + o.step() + " for " + name + ": " + o.error());
                ScriptRunner.staff("§f" + source.replace(":", " ") + "§e failed at step " + o.step() + " for " + name + ": " + o.error() + ".");
            }
        });
        if (!turns) {
            runner.start(job);
            return;
        }
        Tasks.db(plugin, db, () -> store.claim(source, who, cooldown, once, AutomationModule.now()), left -> {
            if (left == null || !p.isOnline() || !runner.running(owner)) return;
            if (left == 0) runner.start(job);
            else Msg.err(p, left < 0 ? "You can only do that once." : "You can do that again in " + Durations.format(left) + ".");
        });
    }

    /** What staff should know about steps that give something away. */
    static String warning(List<Step> steps, long cooldown, boolean once) {
        boolean gives = steps.stream().anyMatch(s -> LOGGED.contains(s.kind()));
        return gives && cooldown == 0 && !once ? "§eIt gives something and has no cooldown, so players can use it again and again." : null;
    }
}
