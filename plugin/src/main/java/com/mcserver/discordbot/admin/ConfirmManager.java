package com.mcserver.discordbot.admin;

import net.dv8tion.jda.api.components.actionrow.ActionRow;
import com.mcserver.discordbot.commands.ReplyPolicy;
import com.mcserver.discordbot.commands.CommandContext;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.components.buttons.Button;

import java.math.BigInteger;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * "Are you sure?" buttons for destructive actions. 30 second expiry, only the invoker can press.
 * Register this object as a JDA listener AND call {@link #ask} from commands.
 * Expired prompts are rejected when pressed (the buttons are not removed from old messages).
 */
public final class ConfirmManager extends ListenerAdapter {

    private static final String PREFIX = "mcconfirm";
    private static final long TTL_SECONDS = 30;

    private record Pending(String userId, Instant expires, Runnable onConfirm) { }

    private final Map<String, Pending> pending = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    public void ask(CommandContext event, String prompt, Runnable onConfirm) {
        Instant now = Instant.now();
        pending.values().removeIf(p -> p.expires().isBefore(now));

        String token = new BigInteger(50, random).toString(36);
        String userId = event.getAuthor().getId();
        pending.put(token, new Pending(userId, now.plusSeconds(TTL_SECONDS), onConfirm));

        event.getChannel()
                .sendMessage(prompt + "\nOnly <@" + userId + "> can answer. Expires in " + TTL_SECONDS + " seconds.")
                .setAllowedMentions(List.<Message.MentionType>of())
                .setComponents(ActionRow.of(
                        Button.danger(PREFIX + ":" + token + ":yes", "Confirm"),
                        Button.secondary(PREFIX + ":" + token + ":no", "Cancel")))
                .queue();
    }

    @Override
    public void onButtonInteraction(ButtonInteractionEvent event) {
        String[] parts = event.getComponentId().split(":");
        if (parts.length != 3 || !parts[0].equals(PREFIX)) return;

        Pending p = pending.get(parts[1]);
        if (p == null || p.expires().isBefore(Instant.now())) {
            pending.remove(parts[1]);
            event.reply("That confirmation expired. Run the command again.").setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.BUTTON_REJECTION)).queue();
            return;
        }
        if (!event.getUser().getId().equals(p.userId())) {
            event.reply("Only the person who ran the command can press this.").setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.BUTTON_REJECTION)).queue();
            return;
        }

        pending.remove(parts[1]);
        if (parts[2].equals("no")) {
            event.editMessage("Cancelled.").setComponents(List.of()).queue();
            return;
        }
        event.editMessage("✅ Confirmed.").setComponents(List.of()).queue();
        try {
            p.onConfirm().run();
        } catch (RuntimeException e) {
            e.printStackTrace(); // TODO phase "hardening": plugin logger
        }
    }
}
