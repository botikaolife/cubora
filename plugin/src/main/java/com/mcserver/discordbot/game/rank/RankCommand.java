package com.mcserver.discordbot.game.rank;

import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.ToIntFunction;

/**
 * /ranks. A player sees their rank, the limits that apply to them and every rank; the console sees the list of ranks.
 * The text comes from {@link RankView}; this class only reads the live values. Ranks are not a module, so the command
 * is always there (with no ranks loaded it says so).
 */
public final class RankCommand implements CommandExecutor {

    private final GameConfig config;
    private final RankManager ranks;
    /** The home limit {@code /sethome} enforces (rank plus {@code minecord.homes.<n>} permissions). */
    private final ToIntFunction<Player> homeLimit;

    public RankCommand(GameConfig config, RankManager ranks, ToIntFunction<Player> homeLimit) {
        this.config = config;
        this.ranks = ranks;
        this.homeLimit = homeLimit;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        RankSet all = ranks.all();
        List<String> lines;
        if (sender instanceof Player player) {
            Optional<Rank> mine = ranks.rankOf(player);
            lines = RankView.forPlayer(all, mine, homeLimit.applyAsInt(player), baseline());
        } else {
            lines = RankView.catalogue(all, Optional.empty(), config.currencySymbol());
        }
        for (String line : lines) Msg.info(sender, line);
        return true;
    }

    private RankView.Baseline baseline() {
        Map<String, Integer> cooldowns = new LinkedHashMap<>();
        for (String kind : Rank.COOLDOWN_KINDS) cooldowns.put(kind, config.cooldownSeconds(kind));
        return new RankView.Baseline(config.warmupSeconds(), cooldowns, config.decimal("rtp.cost", 0), config.currencySymbol());
    }
}
