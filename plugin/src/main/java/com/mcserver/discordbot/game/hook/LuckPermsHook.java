package com.mcserver.discordbot.game.hook;

import com.mcserver.discordbot.settings.SettingsService;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.cacheddata.CachedMetaData;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import org.bukkit.plugin.Plugin;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * The {@code luckperms} module: groups that are named like a rank give that rank, and prefixes work in chat. It only
 * reads; groups are changed with LuckPerms itself.
 */
final class LuckPermsHook extends Hook {

    private final Outside outside;
    private final SettingsService settings;

    LuckPermsHook(Plugin plugin, Outside outside, SettingsService settings) {
        super(plugin, "luckperms", "LuckPerms", "LuckPerms");
        this.outside = outside;
        this.settings = settings;
    }

    @Override
    protected void attach(Plugin other) {
        Link link = new Link();
        outside.prefix = player -> settings.getBoolean("luckperms.prefixes") ? link.meta(player, CachedMetaData::getPrefix) : "";
        outside.suffix = player -> settings.getBoolean("luckperms.prefixes") ? link.meta(player, CachedMetaData::getSuffix) : "";
        outside.groups = player -> settings.getBoolean("luckperms.groups-are-ranks") ? link.groups(player) : Set.of();
    }

    @Override
    protected void detach() {
        outside.prefix = Outside.NOTHING;
        outside.suffix = Outside.NOTHING;
        outside.groups = Outside.NO_GROUPS;
    }

    /** Apart from the hook, so that LuckPerms' classes are first needed when it is there. */
    private static final class Link {
        private final LuckPerms luckPerms = LuckPermsProvider.get();

        String meta(UUID player, Function<CachedMetaData, String> what) {
            User user = luckPerms.getUserManager().getUser(player); // null when they are not online
            String text = user == null ? null : what.apply(user.getCachedData().getMetaData());
            return text == null ? "" : text;
        }

        Set<String> groups(UUID player) {
            User user = luckPerms.getUserManager().getUser(player);
            if (user == null) return Set.of();
            Set<String> out = new HashSet<>();
            for (Group g : user.getInheritedGroups(user.getQueryOptions())) out.add(g.getName().toLowerCase(Locale.ROOT));
            return out;
        }
    }
}
