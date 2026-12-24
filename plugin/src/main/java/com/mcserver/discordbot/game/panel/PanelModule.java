package com.mcserver.discordbot.game.panel;

import com.mcserver.discordbot.compat.ServerCompat;
import com.mcserver.discordbot.game.hook.PlayerFacts;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Function;

/**
 * The {@code panel} module: a small panel at the side of the screen, under the name Cubora. The owner chooses what
 * stands on it; {@code /panel} hides it for one player.
 *
 * <p>Every player needs a scoreboard of their own for this, so the server's teams (rank colours, Minecraft's
 * {@code /team}) are copied onto it. Where the server or another plugin shows its own scoreboard, the panel stays away.
 */
public final class PanelModule implements CommandExecutor, Listener {

    private static final String OBJECTIVE = "cubora_panel";
    /** The names of the teams that hold the lines; no other team starts like this. */
    private static final String LINE = "cbl_";
    private static final int LINES = 10;

    private final Plugin plugin;
    private final SettingsService settings;
    private final PlayerFacts facts;
    private final Function<Player, String> place;
    private final BiPredicate<String, String> off;
    private final NamespacedKey hidden;
    private final Map<UUID, Scoreboard> boards = new HashMap<>();
    private BukkitTask task;

    /** @param place what the player's world is called, or null when the server has only one @param off is a module off in a world */
    public PanelModule(Plugin plugin, SettingsService settings, PlayerFacts facts, Function<Player, String> place, BiPredicate<String, String> off) {
        this.plugin = plugin;
        this.settings = settings;
        this.facts = facts;
        this.place = place;
        this.off = off;
        this.hidden = new NamespacedKey(plugin, "panel-off");
    }

    public void start() {
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20, 20);
    }

    public void stop() {
        if (task != null) task.cancel();
        task = null;
        for (Player p : Bukkit.getOnlinePlayers()) hide(p);
        boards.clear();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            Msg.err(sender, "Only players see the panel.");
            return true;
        }
        var data = p.getPersistentDataContainer();
        if (data.has(hidden, PersistentDataType.BYTE)) {
            data.remove(hidden);
            Msg.ok(p, "The panel is shown again.");
            show(p);
        } else {
            data.set(hidden, PersistentDataType.BYTE, (byte) 1);
            hide(p);
            Msg.ok(p, "The panel is hidden. /panel brings it back.");
        }
        return true;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        boards.remove(event.getPlayer().getUniqueId());
    }

    private void tick() {
        for (Player p : Bukkit.getOnlinePlayers()) show(p);
    }

    private void show(Player p) {
        Scoreboard main = Bukkit.getScoreboardManager().getMainScoreboard();
        boolean wanted = !p.getPersistentDataContainer().has(hidden, PersistentDataType.BYTE)
                && !off.test(p.getWorld().getName(), "panel") && !shows(main);
        Scoreboard mine = boards.get(p.getUniqueId());
        if (!wanted) {
            hide(p);
            return;
        }
        Scoreboard current = p.getScoreboard();
        if (current != main && current != mine) return; // another plugin's
        if (mine == null) {
            mine = Bukkit.getScoreboardManager().getNewScoreboard();
            boards.put(p.getUniqueId(), mine);
        }
        copyTeams(main, mine);
        write(mine, lines(p));
        if (current != mine) p.setScoreboard(mine);
    }

    /** Whether the server's own scoreboard already shows something, which a panel would cover up. */
    private static boolean shows(Scoreboard board) {
        for (DisplaySlot slot : DisplaySlot.values()) if (board.getObjective(slot) != null) return true;
        return false;
    }

    private void hide(Player p) {
        Scoreboard mine = boards.get(p.getUniqueId());
        if (mine != null && p.getScoreboard() == mine) p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
    }

    private List<Component> lines(Player p) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.empty());
        if (settings.getBoolean("panel.name")) lines.add(Component.text(p.getName(), NamedTextColor.WHITE));
        if (settings.getBoolean("panel.rank")) {
            String rank = facts.value(p, "group");
            if (rank == null || rank.isEmpty()) rank = facts.value(p, "rank");
            if (rank != null && !rank.isEmpty()) lines.add(line(p, "Rank", rank.replaceAll("[\u00a7&].", "")));
        }
        if (settings.getBoolean("panel.money") && !off.test(p.getWorld().getName(), "economy")) {
            String money = facts.value(p, "balance");
            if (money != null && !money.isEmpty()) lines.add(line(p, "Money", money));
        }
        String world = settings.getBoolean("panel.world") ? place.apply(p) : null;
        if (world != null) lines.add(line(p, "World", world));
        if (settings.getBoolean("panel.online")) lines.add(line(p, "Online", String.valueOf(Bukkit.getOnlinePlayers().stream().filter(p::canSee).count())));
        if (settings.getBoolean("panel.ping")) lines.add(line(p, "Ping", p.getPing() + " ms"));
        return lines;
    }

    private static Component line(Player p, String label, String value) {
        return Component.text(Msg.tr(p, label) + ": ", NamedTextColor.GRAY).append(Component.text(value, NamedTextColor.WHITE));
    }

    /** Each line is a team with one unseen name, so a new value changes the text without the list flickering. */
    private void write(Scoreboard board, List<Component> lines) {
        Objective objective = board.getObjective(OBJECTIVE);
        if (objective == null) {
            objective = board.registerNewObjective(OBJECTIVE, Criteria.DUMMY, Component.text("Cubora", NamedTextColor.GOLD, TextDecoration.BOLD));
            objective.setDisplaySlot(DisplaySlot.SIDEBAR);
            ServerCompat.hideNumbers(objective);
        }
        for (int i = 0; i < LINES; i++) {
            String entry = "\u00a7" + i + "\u00a7r";
            Team team = board.getTeam(LINE + i);
            if (i >= lines.size()) {
                if (team != null) {
                    board.resetScores(entry);
                    team.unregister();
                }
                continue;
            }
            if (team == null) {
                team = board.registerNewTeam(LINE + i);
                team.addEntry(entry);
            }
            if (!lines.get(i).equals(team.prefix())) team.prefix(lines.get(i));
            int score = lines.size() - i;
            if (!objective.getScore(entry).isScoreSet() || objective.getScore(entry).getScore() != score) objective.getScore(entry).setScore(score);
        }
    }

    private static void copyTeams(Scoreboard from, Scoreboard to) {
        Set<String> names = new HashSet<>();
        for (Team team : from.getTeams()) {
            names.add(team.getName());
            Team copy = to.getTeam(team.getName());
            if (copy == null) copy = to.registerNewTeam(team.getName());
            if (!copy.prefix().equals(team.prefix())) copy.prefix(team.prefix());
            if (!copy.suffix().equals(team.suffix())) copy.suffix(team.suffix());
            if (copy.getColor() != team.getColor()) copy.setColor(team.getColor());
            if (copy.allowFriendlyFire() != team.allowFriendlyFire()) copy.setAllowFriendlyFire(team.allowFriendlyFire());
            if (copy.canSeeFriendlyInvisibles() != team.canSeeFriendlyInvisibles()) copy.setCanSeeFriendlyInvisibles(team.canSeeFriendlyInvisibles());
            for (Team.Option option : Team.Option.values()) {
                if (copy.getOption(option) != team.getOption(option)) copy.setOption(option, team.getOption(option));
            }
            if (!copy.getEntries().equals(team.getEntries())) {
                for (String entry : new ArrayList<>(copy.getEntries())) if (!team.hasEntry(entry)) copy.removeEntry(entry);
                for (String entry : team.getEntries()) if (!copy.hasEntry(entry)) copy.addEntry(entry);
            }
        }
        for (Team team : new ArrayList<>(to.getTeams())) if (!team.getName().startsWith(LINE) && !names.contains(team.getName())) team.unregister();
    }
}
