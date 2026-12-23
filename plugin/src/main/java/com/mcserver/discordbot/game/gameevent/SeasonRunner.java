package com.mcserver.discordbot.game.gameevent;

/** A season only collects the points that arenas and other events hand out, until its time is up. */
final class SeasonRunner extends Runner {

    SeasonRunner(GameEvent event, EventsModule events) {
        super(event, events);
    }

    @Override
    String start() {
        return null;
    }
}
