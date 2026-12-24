package com.mcserver.discordbot.game.lang;

import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The {@code language} module: players read Cubora in the language of their own game, and owners change any text in
 * {@code plugins/Cubora/lang/}. Switched off, everything is the built-in English. {@code /messages} is for staff.
 */
public final class LanguageModule implements CommandExecutor, TabCompleter, Msg.Wording {

    public static final String PERMISSION = "cubora.messages";
    private static final String ENGLISH = "en";
    private static final int SHOWN = 12;

    private final Plugin plugin;
    private final SettingsService settings;
    private volatile Map<String, Phrases> languages = Map.of();
    private volatile Map<String, Phrases> discord = Map.of();
    private List<String> problems = List.of();

    public LanguageModule(Plugin plugin, SettingsService settings) {
        this.plugin = plugin;
        this.settings = settings;
    }

    public void start() throws IOException {
        load();
        Msg.wording(this);
        DiscordWords.use(this::sayOnDiscord);
    }

    public void stop() {
        Msg.wording(null);
        DiscordWords.use(null);
        languages = Map.of();
        discord = Map.of();
    }

    private void load() throws IOException {
        List<String> bad = new ArrayList<>();
        LanguageFiles.Loaded loaded = LanguageFiles.load(folder(), bad::add);
        languages = loaded.minecraft();
        discord = loaded.discord();
        problems = List.copyOf(bad);
        for (String line : bad) plugin.getLogger().warning(line);
    }

    private Path folder() {
        return plugin.getDataFolder().toPath().resolve("lang");
    }

    /** False when the files could not be read; the wording that was loaded stays. */
    public boolean reload() {
        try {
            load();
            return true;
        } catch (IOException e) {
            plugin.getLogger().warning("The language files could not be read: " + e.getMessage());
            return false;
        }
    }

    // ---- what is shown

    @Override
    public String say(CommandSender to, String text) {
        Map<String, Phrases> all = languages;
        Phrases p = all.get(codeFor(to, all));
        return p == null ? text : p.translate(text);
    }

    /** The bot writes one language for everyone: {@code language.discord}, or the server's usual one. */
    private String sayOnDiscord(String text) {
        String code = settings.get("language.discord").trim();
        if (code.isEmpty()) code = settings.get("language.default");
        Phrases p = discord.get(code.toLowerCase(Locale.ROOT));
        return p == null ? text : p.translate(text);
    }

    @Override
    public String prefix() {
        return settings.get("language.prefix").replace('&', '\u00a7');
    }

    /** The language someone reads. {@code to} null = nobody in particular, such as a broadcast. */
    private String codeFor(CommandSender to, Map<String, Phrases> all) {
        String usual = settings.get("language.default").toLowerCase(Locale.ROOT);
        if (to == null) return usual;
        if (!(to instanceof Player p)) return ENGLISH; // logs stay in the language that help and searches use
        return settings.getBoolean("language.follow-client") ? pick(p.locale(), all.keySet(), usual) : usual;
    }

    static String pick(Locale client, java.util.Set<String> have, String usual) {
        String language = client.getLanguage().toLowerCase(Locale.ROOT);
        String full = language + "_" + client.getCountry().toLowerCase(Locale.ROOT);
        if (have.contains(full)) return full;
        return have.contains(language) || language.equals(ENGLISH) ? language : usual;
    }

    // ---- /messages

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERMISSION)) {
            Msg.err(sender, "You don't have permission.");
            return true;
        }
        switch (args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT)) {
            case "status" -> status(sender);
            case "find" -> find(sender, Lookup.rest(args, 1));
            case "reload" -> {
                if (!reload()) Msg.err(sender, "The language files could not be read. See the console.");
                else status(sender);
            }
            default -> Msg.info(sender, "Usage: /messages [status | find <word> | reload]");
        }
        return true;
    }

    private void status(CommandSender sender) {
        List<String> parts = new ArrayList<>();
        languages.forEach((code, p) -> parts.add(code + " (" + p.size() + ")"));
        Msg.info(sender, "Languages and their texts: " + String.join(", ", parts) + ". Everything else is shown in English.");
        Msg.info(sender, "Players without one of these get " + settings.get("language.default") + ". Your own wording goes in plugins/Cubora/lang/.");
        for (String line : problems.subList(0, Math.min(SHOWN, problems.size()))) Msg.err(sender, line);
        if (problems.size() > SHOWN) Msg.err(sender, problems.size() - SHOWN + " more problems are in the console.");
    }

    private void find(CommandSender sender, String word) {
        if (word.length() < 2) {
            Msg.info(sender, "Usage: /messages find <word>");
            return;
        }
        String wanted = word.toLowerCase(Locale.ROOT);
        List<String> hits = LanguageFiles.known().stream().filter(t -> t.toLowerCase(Locale.ROOT).contains(wanted)).toList();
        if (hits.isEmpty()) {
            Msg.info(sender, "No text has that in it. Texts from Minecraft and other plugins are not Cubora's.");
            return;
        }
        for (String text : hits.subList(0, Math.min(SHOWN, hits.size()))) {
            // A component, so that what is shown is never itself reworded.
            sender.sendMessage(Component.text("» " + text, NamedTextColor.GRAY).clickEvent(ClickEvent.copyToClipboard("\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\": \"\""))
                    .hoverEvent(HoverEvent.showText(Component.text("Click to copy a line for lang/en.yml"))));
        }
        if (hits.size() > SHOWN) Msg.info(sender, hits.size() - SHOWN + " more. Use a longer word.");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 && sender.hasPermission(PERMISSION) ? Lookup.matching(List.of("status", "find", "reload"), args) : List.of();
    }
}
