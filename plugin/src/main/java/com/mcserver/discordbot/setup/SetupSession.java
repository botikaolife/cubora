package com.mcserver.discordbot.setup;

import java.time.Duration;
import java.time.Instant;

/** One open {@code /setup} screen. Everything about it is guarded by the session itself. */
final class SetupSession {

    enum Step { WHO, SIZE, USES, LOOK, REVIEW, CUSTOMIZE }

    private static final Duration LIFETIME = Duration.ofMinutes(15);

    final String id;
    final String guildId;
    SetupChoices choices;
    Step step;
    /** True once the preview was seen: an answer then leads back to it instead of to the next question. */
    boolean reviewed;
    /** The shared chat channel picked on the preview, or null. */
    String chatId;
    boolean restyleFound;
    CustomThemeEditor editor;
    String section = CustomThemeEditor.ROLES;
    String selected;
    private Instant expires;

    /** @param saved the answers of the last build, or null on a server that was never set up */
    SetupSession(String id, String guildId, SetupChoices saved) {
        this.id = id;
        this.guildId = guildId;
        this.choices = saved != null ? saved : SetupChoices.usual(Blueprint.Audience.FRIENDS, Blueprint.Size.SMALL);
        this.reviewed = saved != null;
        this.step = saved != null ? Step.REVIEW : Step.WHO;
        touch();
    }

    void touch() {
        expires = Instant.now().plus(LIFETIME);
    }

    boolean expired() {
        return expires.isBefore(Instant.now());
    }

    void answered(SetupChoices next, Step following) {
        choices = next;
        step = reviewed ? Step.REVIEW : following;
    }

    SetupRunner.Order order() {
        return new SetupRunner.Order(choices, chatId, restyleFound);
    }
}
