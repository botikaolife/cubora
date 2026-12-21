package com.mcserver.discordbot.game.trade;

/**
 * The arithmetic of a trade offer: what a click does to one slot, the cursor and the offer. Pure and generic over the
 * item type so it can be tested without a server; {@code TradeManager} plugs in Bukkit's {@code ItemStack}.
 *
 * Rule that makes dupes impossible here: every method only <em>moves</em> amounts between the slot and the cursor (or
 * the offer and the caller). It never creates an amount, and it never hands out a reference that is also kept.
 */
final class OfferOps<T> {

    /** How the item type behaves. */
    interface Stacks<T> {
        boolean similar(T a, T b);

        int amount(T stack);

        void setAmount(T stack, int amount);

        int maxSize(T stack);

        T copy(T stack);
    }

    /** What the cursor holds afterwards ({@code null} = empty) and whether anything changed. */
    record Result<T>(T cursor, boolean changed) { }

    private final Stacks<T> stacks;

    OfferOps(Stacks<T> stacks) {
        this.stacks = stacks;
    }

    private boolean empty(T stack) {
        return stack == null || stacks.amount(stack) <= 0;
    }

    /**
     * A plain left or right click on an offer slot.
     *
     * @param cursor what the player holds ({@code null} or amount 0 = nothing); it is not modified
     */
    Result<T> click(T[] offer, int index, T cursor, boolean right) {
        T inSlot = empty(offer[index]) ? null : offer[index];
        boolean hasCursor = !empty(cursor);
        if (!hasCursor) {
            if (inSlot == null) return new Result<>(null, false);
            int amount = stacks.amount(inSlot);
            if (right && amount > 1) {
                int half = (amount + 1) / 2;
                T taken = stacks.copy(inSlot);
                stacks.setAmount(taken, half);
                stacks.setAmount(inSlot, amount - half);
                return new Result<>(taken, true);
            }
            offer[index] = null;
            return new Result<>(inSlot, true);
        }
        if (inSlot == null) {
            if (right) {
                T one = stacks.copy(cursor);
                stacks.setAmount(one, 1);
                offer[index] = one;
                return new Result<>(remaining(cursor, 1), true);
            }
            offer[index] = stacks.copy(cursor);
            return new Result<>(null, true);
        }
        if (stacks.similar(inSlot, cursor)) {
            int room = stacks.maxSize(inSlot) - stacks.amount(inSlot);
            int move = right ? Math.min(1, room) : Math.min(stacks.amount(cursor), room);
            if (move <= 0) return new Result<>(cursor, false);
            stacks.setAmount(inSlot, stacks.amount(inSlot) + move);
            return new Result<>(remaining(cursor, move), true);
        }
        offer[index] = stacks.copy(cursor);
        return new Result<>(inSlot, true); // the old slot stack is now the cursor; the offer holds a copy of the old cursor
    }

    /** The cursor after {@code moved} items left it: a copy with the rest, or {@code null} when nothing is left. */
    private T remaining(T cursor, int moved) {
        int left = stacks.amount(cursor) - moved;
        if (left <= 0) return null;
        T rest = stacks.copy(cursor);
        stacks.setAmount(rest, left);
        return rest;
    }

    /**
     * Shift-click from the player's own inventory: merges into similar stacks first, then fills the first empty slot.
     * The argument is not modified.
     *
     * @return what did not fit, or {@code null} when everything did
     */
    T shiftIn(T[] offer, T stack) {
        if (empty(stack)) return null;
        T rest = stacks.copy(stack);
        for (int i = 0; i < offer.length && stacks.amount(rest) > 0; i++) {
            T in = offer[i];
            if (empty(in) || !stacks.similar(in, rest) || stacks.amount(in) >= stacks.maxSize(in)) continue;
            int move = Math.min(stacks.amount(rest), stacks.maxSize(in) - stacks.amount(in));
            stacks.setAmount(in, stacks.amount(in) + move);
            stacks.setAmount(rest, stacks.amount(rest) - move);
        }
        for (int i = 0; i < offer.length && stacks.amount(rest) > 0; i++) {
            if (!empty(offer[i])) continue;
            int move = Math.min(stacks.amount(rest), stacks.maxSize(rest)); // an empty slot never gets more than one stack
            T placed = stacks.copy(rest);
            stacks.setAmount(placed, move);
            offer[i] = placed;
            stacks.setAmount(rest, stacks.amount(rest) - move);
        }
        return stacks.amount(rest) > 0 ? rest : null;
    }

    /** Shift-click on an offer slot: removes the whole stack from the offer and returns it ({@code null} if the slot was empty). */
    T shiftOut(T[] offer, int index) {
        if (empty(offer[index])) {
            offer[index] = null;
            return null;
        }
        T out = offer[index];
        offer[index] = null;
        return out;
    }
}
