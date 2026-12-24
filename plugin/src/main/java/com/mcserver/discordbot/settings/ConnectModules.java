package com.mcserver.discordbot.settings;

import java.util.List;
import java.util.Set;

/**
 * The MAJOR-IX modules: other plugins, the developer API, languages and moving data. Each works without the others. All
 * ship switched off, except the API, which does nothing until another plugin asks for it.
 */
public final class ConnectModules {

    /** The ones that need another plugin, in the order {@code /integrations} shows them. */
    public static final List<String> HOOKS = List.of("vault", "placeholders", "luckperms", "bedrock", "worldedit", "regions");

    /** All of them. Presets and profiles leave these alone: they depend on the server's other plugins, not on how it is played. */
    public static final Set<String> IDS = Set.of("vault", "placeholders", "luckperms", "bedrock", "worldedit", "regions", "api", "language", "datamove");

    private ConnectModules() { }

    static void register(ModuleRegistry r) {
        module(r, "vault", "Vault", "Other plugins can use Cubora's money through Vault.", false);
        bool(r, "vault.prefer", false, "Cubora's money comes first when another money plugin is there too. Off = last.");
        r.requires("vault", "economy");

        module(r, "placeholders", "PlaceholderAPI", "Cubora's values for other plugins, and theirs in Cubora's texts.", false);
        bool(r, "placeholders.offer", true, "Other plugins may show %cubora_balance% and the like.");
        bool(r, "placeholders.use", true, "Fills %...% from other plugins in the chat format and the tab list.");

        module(r, "luckperms", "LuckPerms", "LuckPerms groups count as ranks, and its prefixes work in chat.", false);
        bool(r, "luckperms.groups-are-ranks", true, "A group with the name of a rank in ranks.yml gives that rank.");
        bool(r, "luckperms.prefixes", true, "{prefix} and {suffix} in chat.format come from LuckPerms.");

        module(r, "bedrock", "Bedrock players", "Knows who joined through Geyser and Floodgate, and helps where clicking in chat fails.", false);
        bool(r, "bedrock.typed-answers", true, "Tells Bedrock players which command to type where others click in chat.");

        module(r, "worldedit", "WorldEdit", "WorldEdit selections for /mine selection and /arena edit <name> selection.", false);

        module(r, "regions", "WorldGuard", "Claims, factions and random teleports stay out of WorldGuard regions.", false);
        bool(r, "regions.claims", true, "Nobody claims land that a region covers, unless they may build there.");
        bool(r, "regions.random-teleport", true, "Random teleports never land in a region.");

        module(r, "api", "Developer API", "Other plugins can ask Cubora things and hear about its events.", true);
        bool(r, "api.money-changes", true, "Other plugins may give and take money through the API.");
        bool(r, "api.events", true, "Tells other plugins about links, punishments, claims, matches and more.");

        module(r, "language", "Languages", "Texts in the language of each player's game, and your own wording: /messages.", false);
        text(r, "language.default", "en", 6, "Language for players whose own is missing, such as en, hu or pt_br.");
        text(r, "language.discord", "", 6, "Language the bot writes on Discord. Empty = the same as language.default.");
        bool(r, "language.follow-client", true, "Uses the language each player chose in Minecraft. Off = the same for all.");
        text(r, "language.prefix", "&8[&bCubora&8] ", 40, "What stands before Cubora's messages; & colours.");

        module(r, "datamove", "Moving data", "Brings homes, warps and money over from other plugins, and exports: /datamove.", false);
    }

    private static void module(ModuleRegistry r, String id, String name, String description, boolean on) {
        r.register(new ModuleDefinition(id, name, description, ModuleSide.MINECRAFT, on, "gameplay." + id + ".enabled"));
    }

    private static void bool(ModuleRegistry r, String key, boolean def, String description) {
        r.define(SettingDefinition.bool(key, key.substring(0, key.indexOf('.')), def, null, description));
    }

    private static void text(ModuleRegistry r, String key, String def, int max, String description) {
        r.define(SettingDefinition.string(key, key.substring(0, key.indexOf('.')), def, max, null, description));
    }
}
