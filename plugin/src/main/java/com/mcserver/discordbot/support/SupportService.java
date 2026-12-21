package com.mcserver.discordbot.support;

/**
 * The decisions behind {@code /suggest}, {@code /report} and {@code /ticket open}, without any Discord
 * type: clean and limit the text, apply the per-member cooldown, apply the ticket limits. The commands
 * only ask and then act on the answer. One instance is shared by the commands so the cooldowns are shared.
 *
 * The text is checked before the cooldown is used, so a refused (empty or too long) text costs no turn.
 */
public final class SupportService {

    public static final String NO_REASON = "No reason given";

    /** Exactly one of {@code text} (go ahead, post this) and {@code error} (tell the member this) is non-null. */
    public record Verdict(String text, String error) {
        public boolean ok() { return error == null; }
    }

    private final SupportSettings settings;
    private final UserCooldown suggestions = new UserCooldown();
    private final UserCooldown reports = new UserCooldown();

    public SupportService(SupportSettings settings) {
        this.settings = settings;
    }

    public SupportSettings settings() {
        return settings;
    }

    public Verdict suggest(String guildId, String userId, String raw, long nowMillis) {
        SupportText.Cleaned cleaned = SupportText.clean(raw, SupportText.SUGGESTION_MAX, "suggestion");
        if (!cleaned.ok()) return new Verdict(null, cleaned.error());
        long wait = suggestions.tryUse(key(guildId, userId), nowMillis, settings.suggestionCooldown(guildId));
        if (wait > 0) return new Verdict(null, waitMessage("suggest again", wait));
        return new Verdict(cleaned.text(), null);
    }

    public Verdict report(String guildId, String userId, String raw, long nowMillis) {
        SupportText.Cleaned cleaned = SupportText.clean(raw, SupportText.REPORT_REASON_MAX, "reason");
        if (!cleaned.ok()) return new Verdict(null, cleaned.error());
        long wait = reports.tryUse(key(guildId, userId), nowMillis, settings.reportCooldown(guildId));
        if (wait > 0) return new Verdict(null, waitMessage("send another report", wait));
        return new Verdict(cleaned.text(), null);
    }

    /** A post that could not be sent gives the member their turn back. */
    public void suggestionFailed(String guildId, String userId) {
        suggestions.forget(key(guildId, userId));
    }

    public void reportFailed(String guildId, String userId) {
        reports.forget(key(guildId, userId));
    }

    /** The cleaned ticket reason; no reason at all is allowed and becomes {@link #NO_REASON}. Too long is refused. */
    public Verdict ticketReason(String raw) {
        if (raw == null || raw.isBlank()) return new Verdict(NO_REASON, null);
        SupportText.Cleaned cleaned = SupportText.clean(raw, SupportText.TICKET_REASON_MAX, "reason");
        return cleaned.ok() ? new Verdict(cleaned.text(), null) : new Verdict(null, cleaned.error());
    }

    /** Why the member cannot open another ticket (own limit first, then a full category), or null when they can. */
    public String refuseTicket(String guildId, int openByMember, int channelsInCategory, boolean hasCategory) {
        return TicketRules.refuseOpen(openByMember, settings.ticketMaxPerMember(guildId), channelsInCategory, hasCategory);
    }

    private static String key(String guildId, String userId) {
        return guildId + ":" + userId;
    }

    private static String waitMessage(String what, long seconds) {
        return "Slow down: you can " + what + " in " + seconds + (seconds == 1 ? " second." : " seconds.");
    }
}
