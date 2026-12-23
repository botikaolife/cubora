package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.db.Database;

import java.util.UUID;

/** What a linked player lets others see ({@code mc_account_prefs}). Blocking. */
public final class AccountStore {

    /** {@code balance} is null until the player chooses; it counts as private on cards but not as hidden from the top list. */
    public record Privacy(boolean card, boolean discord, Boolean balance) {
        public static final Privacy DEFAULT = new Privacy(true, false, null);

        public boolean showsBalance() { return Boolean.TRUE.equals(balance); }

        public boolean hidesBalance() { return Boolean.FALSE.equals(balance); }
    }

    private final Database db;

    public AccountStore(Database db) {
        this.db = db;
    }

    public Privacy privacy(UUID uuid) {
        Privacy p = db.queryOne("SELECT show_card, show_discord, show_balance FROM mc_account_prefs WHERE uuid = ?", r -> {
            int raw = r.getInt(3);
            Boolean balance = r.wasNull() ? null : (Boolean) (raw == 1); // wasNull speaks of the column read last
            return new Privacy(r.getInt(1) == 1, r.getInt(2) == 1, balance);
        }, uuid.toString());
        return p == null ? Privacy.DEFAULT : p;
    }

    public void setPrivacy(UUID uuid, Privacy p) {
        db.update("INSERT INTO mc_account_prefs(uuid, show_card, show_discord, show_balance) VALUES (?, ?, ?, ?)"
                        + " ON CONFLICT(uuid) DO UPDATE SET show_card = excluded.show_card, show_discord = excluded.show_discord,"
                        + " show_balance = excluded.show_balance",
                uuid.toString(), p.card(), p.discord(), p.balance());
    }
}
