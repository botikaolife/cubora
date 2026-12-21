package com.mcserver.discordbot.commands.server;

import com.mcserver.discordbot.admin.AdminGuard;
import com.mcserver.discordbot.admin.ServerBridge;
import com.mcserver.discordbot.admin.Tier;
import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.util.EmbedUtil;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.World;

import java.util.Locale;

/**
 * {@code !world <time|weather|difficulty|seed|worlds> [value]}. Time, weather and difficulty act on the main
 * (first) world. {@code worlds} is helper tier; everything else is admin tier and audited.
 */
public class WorldCommand implements BotCommand {

    private final AdminGuard guard;
    private final ServerBridge bridge;

    public WorldCommand(AdminGuard guard, ServerBridge bridge) {
        this.guard = guard;
        this.bridge = bridge;
    }

    @Override public String getName() { return "world"; }
    @Override public String getDescription() { return "Set time, weather or difficulty; show the seed or the loaded worlds"; }
    @Override public String getUsage() { return "!world <time|weather|difficulty|seed|worlds> [value]"; }
    @Override public String getExample() { return "!world weather clear"; }
    @Override public String getCategory() { return "Server"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        if (args.length == 0) {
            event.replyPrivate("Usage: `" + getUsage() + "`");
            return;
        }
        try {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "worlds" -> worlds(event);
                case "seed" -> seed(event);
                case "time" -> time(event, args);
                case "weather" -> weather(event, args);
                case "difficulty" -> difficulty(event, args);
                default -> event.replyPrivate("Usage: `" + getUsage() + "`");
            }
        } catch (ServerBridge.ServerCallException e) {
            event.replyPrivate("The server didn't answer in time (is it lagging?). Try again in a moment.");
        }
    }

    private void worlds(CommandContext event) {
        if (!guard.require(event, Tier.HELPER)) return;
        String text = bridge.callSyncBlocking(() -> {
            StringBuilder out = new StringBuilder();
            for (World w : Bukkit.getWorlds()) {
                out.append("• **").append(w.getName()).append("** · ").append(w.getEnvironment().name().toLowerCase(Locale.ROOT))
                        .append(" · ").append(w.getPlayers().size()).append(" players\n");
            }
            return out.toString();
        });
        event.getChannel().sendMessageEmbeds(EmbedUtil.base().setTitle("🌍 Worlds").setDescription(text).build()).queue();
    }

    private void seed(CommandContext event) {
        if (!guard.require(event, Tier.ADMIN)) return;
        long seed = bridge.callSyncBlocking(() -> Bukkit.getWorlds().get(0).getSeed());
        event.replyPrivate("🌱 Seed: `" + seed + "`");
    }

    private void time(CommandContext event, String[] args) {
        if (!guard.require(event, Tier.ADMIN)) return;
        long ticks = parseTime(args.length > 1 ? args[1] : "");
        if (ticks < 0) {
            event.replyPrivate("Time must be `day`, `noon`, `night`, `midnight` or a number from 0 to 24000.");
            return;
        }
        bridge.callSyncBlocking(() -> {
            Bukkit.getWorlds().get(0).setTime(ticks);
            return Boolean.TRUE;
        });
        guard.audit(event, guard.tierOf(event), "world.time", args[1].toLowerCase(Locale.ROOT));
        event.getChannel().sendMessage("🕒 Time set to **" + args[1].toLowerCase(Locale.ROOT) + "**.").queue();
    }

    /** day=1000, noon=6000, night=13000, midnight=18000 (vanilla's own values); -1 if invalid. */
    static long parseTime(String value) {
        switch (value.toLowerCase(Locale.ROOT)) {
            case "day": return 1000;
            case "noon": return 6000;
            case "night": return 13000;
            case "midnight": return 18000;
            default:
                try {
                    long n = Long.parseLong(value);
                    return n >= 0 && n <= 24000 ? n : -1;
                } catch (NumberFormatException e) {
                    return -1;
                }
        }
    }

    private void weather(CommandContext event, String[] args) {
        if (!guard.require(event, Tier.ADMIN)) return;
        String value = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        if (!value.equals("clear") && !value.equals("rain") && !value.equals("thunder")) {
            event.replyPrivate("Weather must be `clear`, `rain` or `thunder`.");
            return;
        }
        bridge.callSyncBlocking(() -> {
            World w = Bukkit.getWorlds().get(0);
            w.setStorm(!value.equals("clear"));
            w.setThundering(value.equals("thunder"));
            return Boolean.TRUE;
        });
        guard.audit(event, guard.tierOf(event), "world.weather", value);
        event.getChannel().sendMessage("🌦️ Weather set to **" + value + "**.").queue();
    }

    private void difficulty(CommandContext event, String[] args) {
        if (!guard.require(event, Tier.ADMIN)) return;
        String value = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        Difficulty parsed = null;
        for (Difficulty d : Difficulty.values()) {
            if (d.name().toLowerCase(Locale.ROOT).equals(value)) parsed = d;
        }
        if (parsed == null) {
            event.replyPrivate("Difficulty must be `peaceful`, `easy`, `normal` or `hard`.");
            return;
        }
        final Difficulty chosen = parsed;
        bridge.callSyncBlocking(() -> {
            Bukkit.getWorlds().get(0).setDifficulty(chosen);
            return Boolean.TRUE;
        });
        guard.audit(event, guard.tierOf(event), "world.difficulty", value);
        event.getChannel().sendMessage("⚔️ Difficulty set to **" + value + "**.").queue();
    }
}
