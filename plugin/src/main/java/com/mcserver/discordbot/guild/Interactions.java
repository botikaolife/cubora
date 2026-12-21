package com.mcserver.discordbot.guild;

import com.mcserver.discordbot.commands.ReplyPolicy;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * One router for every button, select menu and modal of the community modules. Component ids look like
 * {@code mc:<handler>:<arg>:<arg>}; ids of other features (the setup wizard, confirmations) are ignored.
 *
 * <p>Before a handler runs, the router checks that the handler is known and that its module is on in the server
 * where it was pressed. A handler that throws never leaves the person with "This interaction failed": the router
 * answers privately, or follows up if the handler had already answered. Handlers must still check the presser's
 * permissions and the current state themselves, because a button can be pressed long after it was posted.
 */
public final class Interactions extends ListenerAdapter {

    public static final String PREFIX = "mc";
    /** Discord's limit for a component or modal id. */
    public static final int MAX_ID = 100;

    public interface Handler {
        default void button(ButtonInteractionEvent event, String[] args) {
            Interactions.reply(event, "This button no longer does anything.");
        }

        default void select(StringSelectInteractionEvent event, String[] args) {
            Interactions.reply(event, "This menu no longer does anything.");
        }

        default void modal(ModalInteractionEvent event, String[] args) {
            Interactions.reply(event, "This form no longer does anything.");
        }
    }

    private record Entry(String moduleId, Handler handler) { }

    private final Map<String, Entry> handlers = new ConcurrentHashMap<>();
    private final GuildModules modules;
    private final Consumer<String> warn;

    public Interactions(GuildModules modules, Consumer<String> warn) {
        this.modules = modules;
        this.warn = warn;
    }

    /** Registers the handler for ids starting {@code mc:<key>:}. {@code moduleId} may be null for core features. */
    public void register(String key, String moduleId, Handler handler) {
        if (key.contains(":")) throw new IllegalArgumentException("bad handler key " + key);
        handlers.put(key, new Entry(moduleId, handler));
    }

    /** Builds a component id. Throws when it would be longer than Discord allows, so a bad id never reaches Discord. */
    public static String id(String key, Object... args) {
        StringBuilder sb = new StringBuilder(PREFIX).append(':').append(key);
        for (Object arg : args) sb.append(':').append(arg);
        if (sb.length() > MAX_ID) throw new IllegalArgumentException("component id too long: " + sb);
        return sb.toString();
    }

    /** The handler key and arguments of an id, or null when the id is not one of ours. */
    static String[] parse(String componentId) {
        if (componentId == null || !componentId.startsWith(PREFIX + ":")) return null;
        String[] parts = componentId.split(":", -1);
        return parts.length < 2 || parts[1].isEmpty() ? null : parts;
    }

    @Override
    public void onButtonInteraction(ButtonInteractionEvent event) {
        dispatch(event, event.getComponentId(), (entry, args) -> entry.handler().button(event, args));
    }

    @Override
    public void onStringSelectInteraction(StringSelectInteractionEvent event) {
        dispatch(event, event.getComponentId(), (entry, args) -> entry.handler().select(event, args));
    }

    @Override
    public void onModalInteraction(ModalInteractionEvent event) {
        dispatch(event, event.getModalId(), (entry, args) -> entry.handler().modal(event, args));
    }

    private interface Call {
        void run(Entry entry, String[] args);
    }

    private void dispatch(IReplyCallback event, String rawId, Call call) {
        String[] parts = parse(rawId);
        if (parts == null) return;
        Entry entry = handlers.get(parts[1]);
        if (entry == null) {
            reply(event, "This button is from a feature that is no longer running.");
            return;
        }
        String guildId = event.getGuild() == null ? null : event.getGuild().getId();
        if (entry.moduleId() != null && guildId != null && !modules.isOn(guildId, entry.moduleId())) {
            reply(event, "That feature (" + modules.displayName(entry.moduleId()) + ") is switched off in this server.");
            return;
        }
        String[] args = new String[parts.length - 2];
        System.arraycopy(parts, 2, args, 0, args.length);
        try {
            call.run(entry, args);
        } catch (RuntimeException e) {
            warn.accept("Interaction " + rawId + " failed: " + e);
            reply(event, "Something went wrong with that. Nothing was changed; please try again.");
        }
    }

    /**
     * Answers privately, whether or not the interaction was already acknowledged. Failures to answer (an expired
     * interaction, a deleted channel) are swallowed: there is nobody left to tell.
     */
    public static void reply(IReplyCallback event, String text) {
        boolean ephemeral = ReplyPolicy.isPrivate(ReplyPolicy.Surface.BUTTON_REJECTION);
        if (event.isAcknowledged()) {
            event.getHook().sendMessage(text).setEphemeral(ephemeral).queue(ok -> { }, err -> { });
        } else {
            event.reply(text).setEphemeral(ephemeral).queue(ok -> { }, err -> { });
        }
    }
}
