package com.mcserver.discordbot.game.hook;

import com.mcserver.discordbot.settings.SettingsService;
import me.clip.placeholderapi.PlaceholderAPI;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;

/** The {@code placeholders} module: gives PlaceholderAPI Minecord's values, and fills other plugins' values into the owner's texts. */
final class PlaceholdersHook extends Hook {

    private final Outside outside;
    private final SettingsService settings;
    private final PlayerFacts facts;
    private Link link;

    PlaceholdersHook(Plugin plugin, Outside outside, SettingsService settings, PlayerFacts facts) {
        super(plugin, "placeholders", "PlaceholderAPI", "PlaceholderAPI");
        this.outside = outside;
        this.settings = settings;
        this.facts = facts;
    }

    @Override
    protected void attach(Plugin other) {
        link = new Link();
        link.start();
    }

    @Override
    protected void detach() {
        link.stop();
        link = null;
    }

    /** Apart from the hook, so that PlaceholderAPI's classes are first needed when it is there. */
    private final class Link {
        private final PlaceholderExpansion ours = new Values(plugin.getDescription().getVersion(), (player, name) -> settings.getBoolean("placeholders.offer") ? facts.value(player, name) : null);

        void start() {
            if (!ours.register()) throw new IllegalStateException("it refused Minecord's values");
            outside.text = (player, text) -> settings.getBoolean("placeholders.use") ? PlaceholderAPI.setPlaceholders((OfflinePlayer) player, text) : text;
        }

        void stop() {
            outside.text = Outside.NO_TEXT;
            ours.unregister();
        }
    }

    private static final class Values extends PlaceholderExpansion {
        private final String version;
        private final java.util.function.BiFunction<OfflinePlayer, String, String> source;

        Values(String version, java.util.function.BiFunction<OfflinePlayer, String, String> source) {
            this.version = version;
            this.source = source;
        }

        @Override public String getIdentifier() { return "minecord"; }
        @Override public String getAuthor() { return "Minecord contributors"; }
        @Override public String getVersion() { return version; }
        /** Stays after {@code /papi reload}. */
        @Override public boolean persist() { return true; }
        @Override public String onRequest(OfflinePlayer player, String name) { return source.apply(player, name); }
    }
}
