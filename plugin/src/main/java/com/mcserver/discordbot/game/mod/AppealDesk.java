package com.mcserver.discordbot.game.mod;

import java.util.UUID;

/** Sending and deciding appeals, shared by {@code /appeal(s)} in Minecraft and {@code /mcappeal} on Discord. Blocking. */
public final class AppealDesk {

    private final AppealStore store;
    private final ModService mod;
    private final SanctionStore sanctions;

    public AppealDesk(AppealStore store, ModService mod, SanctionStore sanctions) {
        this.store = store;
        this.mod = mod;
        this.sanctions = sanctions;
    }

    public AppealStore store() {
        return store;
    }

    /** Stores an appeal. Returns why it was refused, or null when it was sent. */
    public String submit(UUID player, String name, AppealStore.CaseRef ref, String text, long now) {
        boolean mine;
        if (ref.sanction()) {
            Sanction s = sanctions.get(ref.id());
            mine = s != null && s.target().equals(player);
        } else {
            mine = mod.history(player).stream().anyMatch(p -> p.id() == ref.id());
        }
        if (!mine) return "That case is not on your record.";
        if (store.hasOpen(player, ref.text())) return "You already appealed that case; staff will answer.";
        store.add(player, name, ref.text(), text, now);
        return null;
    }

    /** Closes an open appeal and, when accepted, lifts the punishment. Null when the appeal is not open. */
    public AppealStore.Appeal decide(long appealId, boolean accept, String by, String note, long now) {
        AppealStore.Appeal appeal = store.get(appealId);
        if (appeal == null || !"OPEN".equals(appeal.status())) return null;
        if (!store.decide(appealId, accept, by, note, now)) return null;
        if (accept) {
            AppealStore.CaseRef ref = AppealStore.parse(appeal.caseRef());
            if (ref != null && ref.sanction()) sanctions.revoke(ref.id(), now, by);
            else if (ref != null) mod.revoke(ref.id(), by);
        }
        return appeal;
    }
}
