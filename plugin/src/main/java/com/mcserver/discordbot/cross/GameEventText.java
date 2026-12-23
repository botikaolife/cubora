package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.bridge.BridgeFormat;
import com.mcserver.discordbot.game.arena.GameKind;
import com.mcserver.discordbot.game.gameevent.EventRules;
import com.mcserver.discordbot.game.gameevent.EventType;
import com.mcserver.discordbot.game.gameevent.GameEvent;
import com.mcserver.discordbot.game.gameevent.GameEvent.Prize;
import com.mcserver.discordbot.game.gameevent.GameEvent.Status;

import java.util.List;
import java.util.UUID;

/** How a Minecraft event reads on Discord. Pure. */
final class GameEventText {

    private GameEventText() { }

    static String plain(String text) {
        return BridgeFormat.escapeMarkdown(BridgeFormat.stripLegacyCodes(text));
    }

    /** Everything about one event. Changes only when there is something new to show. */
    static String body(GameEvent e, String currency) {
        StringBuilder sb = new StringBuilder("**").append(e.type.label).append("**: ").append(e.type.how);
        if (e.type == EventType.TOURNAMENT) sb.append("\nGame: ").append(GameKind.find(e.option("game")).label);
        if (e.type == EventType.GOAL) sb.append("\nGoal: ").append(e.goal());
        switch (e.status) {
            case SCHEDULED -> sb.append("\nStarts <t:").append(e.startsAt).append(":F> (<t:").append(e.startsAt).append(":R>)\nSigned up: ").append(e.entries.size());
            case RUNNING -> {
                sb.append("\n🟢 On now").append(e.minutes > 0 ? ", until <t:" + e.endsAt() + ":f>" : "");
                if (e.type == EventType.GOAL) sb.append("\nSo far: ").append(percent(e)).append('%');
                sb.append("\nTaking part: ").append(e.entries.size());
            }
            case DONE -> sb.append("\n🏁 Over: ").append(plain(e.result));
            case CANCELLED -> sb.append("\nCalled off: ").append(plain(e.result));
        }
        if (e.status == Status.SCHEDULED || e.status == Status.RUNNING) {
            for (Prize p : e.prizes) sb.append("\n🎁 ").append(p.place() == 0 ? "Everyone who takes part" : "Place " + p.place()).append(": ").append(plain(p.reward().describe(currency)));
        }
        return CrossContext.clip(sb.toString(), 3500);
    }

    /** In steps of five, so the message is not edited all the time. */
    static long percent(GameEvent e) {
        return Math.min(100, e.total() * 100 / Math.max(1, e.number("amount"))) / 5 * 5;
    }

    static String top(GameEvent e, int max) {
        List<List<UUID>> ranking = e.ranking();
        StringBuilder sb = new StringBuilder();
        int shown = 0;
        for (int g = 0; g < ranking.size(); g++) {
            for (UUID u : ranking.get(g)) {
                if (shown++ >= max) return sb.toString();
                GameEvent.Entry entry = e.entries.get(u);
                sb.append(EventRules.place(ranking, g)).append(". **").append(plain(entry.name)).append("**")
                        .append(e.type == EventType.TOURNAMENT ? "" : " " + entry.score).append('\n');
            }
        }
        return sb.toString();
    }
}
