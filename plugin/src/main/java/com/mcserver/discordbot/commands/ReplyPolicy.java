package com.mcserver.discordbot.commands;

/**
 * The one place that says whether a Discord reply is private (only the person who acted sees it) or shared
 * (everyone in the channel sees it). The rule is: a UI or result that other people can use or learn from is
 * shared; a refusal, a usage hint, a validation error, a personal result or a one-person session is private.
 *
 * No Discord types, so the table is unit tested. Callers ask {@link #isPrivate(Surface)} instead of writing
 * {@code true} or {@code false} at the call site, so changing a decision is one edit here plus its test.
 */
public final class ReplyPolicy {

    public enum Visibility { SHARED, PRIVATE }

    /** Every kind of reply the bot sends to an interaction, with the reason it is shared or private. */
    public enum Surface {
        /** Output of an ordinary command (a moderation result, a poll, a stat card): others see what happened. */
        COMMAND_OUTPUT(Visibility.SHARED),
        /** The "thinking" acknowledgement of a spec-driven slash command. It is removed once the command has run. */
        COMMAND_PLACEHOLDER(Visibility.PRIVATE),
        /** Usage hints, permission refusals, validation errors and failures: only the invoker needs them. */
        ERROR(Visibility.PRIVATE),
        /** A result about the invoker only (unlinking, "check your DMs"). */
        PERSONAL_RESULT(Visibility.PRIVATE),
        /** The /setup wizard: an owner-or-admin session with an unsaved draft; its buttons are bound to the invoker. */
        SETUP_WIZARD(Visibility.PRIVATE),
        /** {@code /ticket open}: the reply only points at the new channel, which is the shared UI. */
        TICKET_OPEN(Visibility.PRIVATE),
        /** {@code /ticket close}: everyone inside the ticket channel should see that it is closing. */
        TICKET_CLOSE(Visibility.SHARED),
        /** {@code /help} and {@code /stats}: public panels others can read. */
        INFO_PANEL(Visibility.SHARED),
        /** A confirmation prompt: others see that a destructive action is waiting; only the invoker can press. */
        CONFIRM_PROMPT(Visibility.SHARED),
        /** "Only the person who ran it can press this" and "expired": said to the person who pressed. */
        BUTTON_REJECTION(Visibility.PRIVATE);

        private final Visibility visibility;

        Surface(Visibility visibility) {
            this.visibility = visibility;
        }

        public Visibility visibility() {
            return visibility;
        }
    }

    private ReplyPolicy() { }

    public static Visibility of(Surface surface) {
        return surface.visibility();
    }

    /** True when the reply must be ephemeral. */
    public static boolean isPrivate(Surface surface) {
        return surface.visibility() == Visibility.PRIVATE;
    }
}
