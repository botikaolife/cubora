package com.mcserver.discordbot.game.trade;

import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** State of one open trade: what each side offers and whether they pressed Ready. Main-thread only. */
final class TradeSession {

    static final int SLOTS = 20; // 4 columns x 5 rows per side

    enum State { OPEN, COUNTDOWN, FINALIZING, DONE }

    final UUID a;
    final UUID b;
    final ItemStack[] offerA = new ItemStack[SLOTS];
    final ItemStack[] offerB = new ItemStack[SLOTS];
    long moneyA;
    long moneyB;
    boolean readyA;
    boolean readyB;
    State state = State.OPEN;
    int countdown;
    org.bukkit.scheduler.BukkitTask countdownTask;

    TradeSession(UUID a, UUID b) {
        this.a = a;
        this.b = b;
    }

    boolean involves(UUID uuid) {
        return a.equals(uuid) || b.equals(uuid);
    }

    UUID other(UUID uuid) {
        return a.equals(uuid) ? b : a;
    }

    ItemStack[] offerOf(UUID uuid) {
        return a.equals(uuid) ? offerA : offerB;
    }

    long moneyOf(UUID uuid) {
        return a.equals(uuid) ? moneyA : moneyB;
    }

    void setMoney(UUID uuid, long cents) {
        if (a.equals(uuid)) moneyA = cents; else moneyB = cents;
    }

    boolean readyOf(UUID uuid) {
        return a.equals(uuid) ? readyA : readyB;
    }

    void setReady(UUID uuid, boolean ready) {
        if (a.equals(uuid)) readyA = ready; else readyB = ready;
    }

    boolean bothReady() {
        return readyA && readyB;
    }

    void unreadyBoth() {
        readyA = false;
        readyB = false;
    }

    static List<ItemStack> items(ItemStack[] offer) {
        List<ItemStack> list = new ArrayList<>();
        for (ItemStack item : offer) if (item != null && !item.getType().isAir()) list.add(item.clone());
        return list;
    }
}
