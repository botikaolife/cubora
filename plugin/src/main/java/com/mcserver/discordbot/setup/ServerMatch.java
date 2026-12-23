package com.mcserver.discordbot.setup;

import java.text.Normalizer;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Finds which roles and channels of a real server already are the parts of a theme. In this order: the channel an
 * admin picked, what {@code /setup} made earlier, then a name that means the same. Names are compared without their
 * decoration, so {@code 💬」general} is the same channel as {@code general}, and the shared chat is also found when it
 * is just called "chat". Pure: the server comes in as a {@link Snapshot}.
 *
 * One object is used for one plan: a thing it handed out for one part is not handed out for another.
 */
public final class ServerMatch implements SetupPlanner.Existing {

    /** One role, category or channel. @param parentId the category of a channel, else null */
    public record Thing(String id, SetupPlanner.Type type, String name, String parentId) { }

    /**
     * @param things roles (without @everyone and the ones bots bring), categories, text and voice channels
     * @param other  channels of any other kind
     * @param people members that are not bots
     */
    public record Snapshot(List<Thing> things, int other, int people) {
        long count(SetupPlanner.Type type) {
            return things.stream().filter(t -> t.type() == type).count();
        }

        Thing first(SetupPlanner.Type type) {
            return things.stream().filter(t -> t.type() == type).findFirst().orElse(null);
        }

        /** A server as Discord makes it: at most one text and one voice channel, no roles, nobody but its owner. */
        public boolean untouched() {
            return people <= 1 && other == 0 && count(SetupPlanner.Type.ROLE) == 0 && count(SetupPlanner.Type.CATEGORY) <= 2
                    && count(SetupPlanner.Type.TEXT) <= 1 && count(SetupPlanner.Type.VOICE) <= 1;
        }
    }

    /** Names people give their main chat, best guess first. */
    private static final List<String> CHAT_NAMES = List.of("general", "chat", "general-chat", "main-chat", "main",
            "minecraft-chat", "mc-chat", "server-chat", "global-chat", "global", "általános", "lobby", "talk");

    private final Snapshot server;
    private final MadeItems made;
    private final boolean restyleFound;
    private final Map<String, String> fixed = new LinkedHashMap<>();
    private final Set<String> adopted = new HashSet<>();
    private final Set<String> taken = new HashSet<>();

    /**
     * @param chatId       the channel an admin picked as the shared chat, or null
     * @param restyleFound also rename things that were found by name (only when an admin asked for it)
     */
    public ServerMatch(Snapshot server, MadeItems made, String chatId, boolean restyleFound) {
        this.server = server;
        this.made = made;
        this.restyleFound = restyleFound;
        if (server.untouched()) adoptDefaults();
        if (chatId != null && byId(chatId, SetupPlanner.Type.TEXT) != null) {
            fixed.values().remove(chatId);
            fixed.put(Blueprint.CHAT, chatId);
        }
        taken.addAll(fixed.values());
        made.items().forEach((key, item) -> {
            if (!fixed.containsKey(key)) taken.add(item.id());
        });
    }

    /** An empty new server: its two default channels and their categories become ours, so nothing plain is left over. */
    private void adoptDefaults() {
        adopt(server.first(SetupPlanner.Type.TEXT), Blueprint.CHAT, Blueprint.TALK);
        adopt(server.first(SetupPlanner.Type.VOICE), Blueprint.FIRST_VOICE, Blueprint.VOICE);
    }

    private void adopt(Thing channel, String key, String categoryKey) {
        if (channel == null) return;
        fixed.put(key, channel.id());
        adopted.add(channel.id());
        if (channel.parentId() != null && !fixed.containsValue(channel.parentId())) {
            fixed.put(categoryKey, channel.parentId());
            adopted.add(channel.parentId());
        }
    }

    @Override
    public SetupPlanner.Match find(SetupPlanner.Type type, String key, String name) {
        Thing thing = byId(fixed.get(key), type);
        if (thing != null) {
            return match(thing, name, adopted.contains(thing.id()) || restyleFound || stillOurs(key, thing));
        }
        MadeItems.Made earlier = made.items().get(key);
        thing = earlier == null ? null : byId(earlier.id(), type);
        if (thing != null) return match(thing, name, restyleFound || stillOurs(key, thing));
        thing = byName(type, key, name);
        if (thing == null) return null;
        taken.add(thing.id());
        return match(thing, name, restyleFound);
    }

    private static SetupPlanner.Match match(Thing thing, String name, boolean mayRename) {
        return new SetupPlanner.Match(thing.id(), thing.name(), mayRename && !thing.name().equals(name));
    }

    private boolean stillOurs(String key, Thing thing) {
        MadeItems.Made item = made.items().get(key);
        return item != null && item.id().equals(thing.id()) && item.name().equals(thing.name());
    }

    private Thing byId(String id, SetupPlanner.Type type) {
        if (id == null) return null;
        for (Thing thing : server.things()) if (thing.id().equals(id) && thing.type() == type) return thing;
        return null;
    }

    private Thing byName(SetupPlanner.Type type, String key, String name) {
        for (Thing thing : server.things()) {
            if (free(thing, type) && thing.name().equalsIgnoreCase(name)) return thing;
        }
        String plain = plain(name);
        for (Thing thing : server.things()) {
            if (free(thing, type) && !plain.isEmpty() && (plain(thing.name()).equals(plain) || plain(thing.name()).equals(key))) return thing;
        }
        if (!key.equals(Blueprint.CHAT) || type != SetupPlanner.Type.TEXT) return null;
        for (String guess : CHAT_NAMES) {
            for (Thing thing : server.things()) if (free(thing, type) && plain(thing.name()).equals(guess)) return thing;
        }
        return null;
    }

    private boolean free(Thing thing, SetupPlanner.Type type) {
        return thing.type() == type && !taken.contains(thing.id());
    }

    /** A name without emojis, brackets and lines: {@code ╭─ 💬 Main Chat} becomes {@code main-chat}. */
    static String plain(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", "-").replaceAll("^-|-$", "");
    }
}
