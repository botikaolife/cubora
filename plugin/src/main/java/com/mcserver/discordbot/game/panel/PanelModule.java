package com.mcserver.discordbot.game.panel;

import com.mcserver.discordbot.compat.ServerCompat;
import com.mcserver.discordbot.game.hook.PlayerFacts;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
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
import java.util.function.Predicate;

/**
 * The {@code panel} module: a small panel at the side of the screen. The owner chooses its title, colour and
 * what stands on it, and can switch it off for single worlds; {@code /panel} hides it for one player.
 *
 * <p>Every player needs a scoreboard of their own for this, so the server's teams (rank colours, Minecraft's
 * {@code /team}) are copied onto it. Where the server or another plugin shows its own scoreboard, the panel stays away.
 */
public final class PanelModule implements CommandExecutor, Listener {

    private static final String OBJECTIVE = "cubora_panel";
    /** The names of the teams that hold the lines; no other team starts like this. */
    private static final String LINE = "cbl_";
    private static final int LINES = 15;

    private final Plugin plugin;
    private final SettingsService settings;
    private final PlayerFacts facts;
    private final Function<Player, String> place;
    private final BiPredicate<String, String> off;
    private final Predicate<Player> lobby;
    private final NamespacedKey hidden;
    private final Map<UUID, Scoreboard> boards = new HashMap<>();
    private BukkitTask task;

    /** @param place what the player's world is called, or null when the server has only one @param off is a module off in a world @param lobby is the player in the lobby */
    public PanelModule(Plugin plugin, SettingsService settings, PlayerFacts facts, Function<Player, String> place, BiPredicate<String, String> off, Predicate<Player> lobby) {
        this.plugin = plugin;
        this.settings = settings;
        this.facts = facts;
        this.place = place;
        this.off = off;
        this.lobby = lobby;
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
                && !off.test(p.getWorld().getName(), "panel") && (settings.getBoolean("panel.lobby") || !lobby.test(p)) && !shows(main);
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
        TextColor accent = PanelLook.colour(settings.get("panel.colour"));
        String world = p.getWorld().getName();
        boolean atLobby = lobby.test(p);
        List<List<Component>> parts = new ArrayList<>(List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>()));
        List<Component> who = parts.get(0);
        if (settings.getBoolean("panel.name")) who.add(bar(accent).append(Component.text(p.getName(), NamedTextColor.WHITE, TextDecoration.BOLD)));
        if (settings.getBoolean("panel.rank")) add(who, accent, p, "Rank", fact(p, "rank"));
        if (settings.getBoolean("panel.playtime")) add(who, accent, p, "Played", fact(p, "playtime"));
        if (settings.getBoolean("panel.kills") && !atLobby) add(who, accent, p, "Kills", fact(p, "kills"));
        if (settings.getBoolean("panel.deaths") && !atLobby) add(who, accent, p, "Deaths", fact(p, "deaths"));
        if (settings.getBoolean("panel.money")) add(who, accent, p, "Money", fact(p, "money"));
        List<Component> server = parts.get(1);
        if (settings.getBoolean("panel.world")) add(server, accent, p, "World", place.apply(p));
        if (settings.getBoolean("panel.online")) add(server, accent, p, "Online", fact(p, "online"));
        if (settings.getBoolean("panel.ping")) add(server, accent, p, "Ping", p.getPing() + " ms");
        for (String own : PanelLook.own(settings.get("panel.text"), key -> fact(p, key))) parts.get(2).add(LegacyComponentSerializer.legacySection().deserialize(own));
        // An empty line before every part that has something in it.
        List<Component> lines = new ArrayList<>();
        for (List<Component> part : parts) {
            if (part.isEmpty()) continue;
            lines.add(Component.empty());
            lines.addAll(part);
        }
        return lines.size() > LINES ? lines.subList(0, LINES) : lines;
    }

    /** What stands for a word such as {@code money}; empty when there is nothing to show here. */
    private String fact(Player p, String key) {
        String value = switch (key) {
            case "player" -> p.getName();
            case "world" -> place.apply(p);
            case "online" -> String.valueOf(Bukkit.getOnlinePlayers().stream().filter(p::canSee).count());
            case "ping" -> String.valueOf(p.getPing());
            // Money is only shown where it can be used.
            case "money" -> lobby.test(p) || off.test(p.getWorld().getName(), "economy") ? "" : facts.value(p, "balance");
            case "rank" -> {
                String group = facts.value(p, "group");
                String rank = group == null || group.isEmpty() ? facts.value(p, "rank") : group;
                yield rank == null ? "" : rank.replaceAll("[\u00a7&].", "");
            }
            case "kills", "deaths", "playtime" -> off.test(p.getWorld().getName(), "stats") ? "" : facts.value(p, key);
            default -> null;
        };
        return value == null && !PanelLook.WORDS.contains(key) ? null : value == null ? "" : value;
    }

    private static Component bar(TextColor accent) {
        return Component.text("\u2503 ", accent);
    }

    private static void add(List<Component> to, TextColor accent, Player p, String label, String value) {
        if (value == null || value.isEmpty()) return;
        to.add(bar(accent).append(Component.text(Msg.tr(p, label) + " ", NamedTextColor.GRAY)).append(Component.text(value, accent)));
    }

    private Component title() {
        String text = settings.get("panel.title").strip();
        if (text.isEmpty()) text = "Cubora";
        return text.contains("&") ? LegacyComponentSerializer.legacyAmpersand().deserialize(text)
                : Component.text(text, PanelLook.colour(settings.get("panel.colour")), TextDecoration.BOLD);
    }

    /** Each line is a team with one unseen name, so a new value changes the text without the list flickering. */
    private void write(Scoreboard board, List<Component> lines) {
        Objective objective = board.getObjective(OBJECTIVE);
        if (objective == null) {
            objective = board.registerNewObjective(OBJECTIVE, Criteria.DUMMY, title());
            objective.setDisplaySlot(DisplaySlot.SIDEBAR);
            ServerCompat.hideNumbers(objective);
        }
        Component title = title();
        if (!title.equals(objective.displayName())) objective.displayName(title);
        for (int i = 0; i < LINES; i++) {
            String entry = "\u00a7" + Integer.toHexString(i) + "\u00a7r";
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
