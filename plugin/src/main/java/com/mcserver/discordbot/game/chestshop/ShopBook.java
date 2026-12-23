package com.mcserver.discordbot.game.chestshop;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Every chest shop, found by its chest or its sign, and the sums of a trade. Pure. Main thread only. */
public final class ShopBook {

    /** One block. */
    public record Spot(String world, int x, int y, int z) { }

    /**
     * @param item  one of the item, as {@code Inventories.encode} writes it
     * @param label the item in words
     * @param lot   items that change hands per click
     * @param sell  what a customer pays for a lot, in cents; 0 = not for sale
     * @param buy   what the owner pays for a lot; 0 = not wanted
     */
    public record Shop(long id, UUID owner, String ownerName, Spot chest, Spot sign, String item, String label, int lot, long sell, long buy) {
        public Shop priced(long sell, long buy) {
            return new Shop(id, owner, ownerName, chest, sign, item, label, lot, sell, buy);
        }

        /** The price a customer sees for buying from the shop or selling to it. */
        public long price(boolean customerBuys) {
            return customerBuys ? sell : buy;
        }
    }

    private final Map<Long, Shop> byId = new LinkedHashMap<>();
    private final Map<Spot, Long> spots = new HashMap<>();

    public void put(Shop s) {
        remove(s.id);
        byId.put(s.id, s);
        spots.put(s.chest, s.id);
        spots.put(s.sign, s.id);
    }

    public Shop remove(long id) {
        Shop s = byId.remove(id);
        if (s != null) {
            spots.remove(s.chest);
            spots.remove(s.sign);
        }
        return s;
    }

    public Shop byId(long id) {
        return byId.get(id);
    }

    /** The shop whose chest or sign this block is, or null. */
    public Shop at(Spot spot) {
        Long id = spots.get(spot);
        return id == null ? null : byId.get(id);
    }

    public Collection<Shop> all() {
        return List.copyOf(byId.values());
    }

    public List<Shop> of(UUID owner) {
        List<Shop> out = new ArrayList<>();
        for (Shop s : byId.values()) if (s.owner.equals(owner)) out.add(s);
        return out;
    }

    public boolean isEmpty() {
        return byId.isEmpty();
    }

    public void clear() {
        byId.clear();
        spots.clear();
    }

    // ---- sums

    /** Lots that can change hands, given what there is and a limit. */
    public static int lots(int items, int lot, int wanted) {
        return Math.max(0, Math.min(wanted, items / lot));
    }

    /** Why these two prices can't go together, or null. Buying dearer than selling would hand out money for free. */
    public static String problem(long sell, long buy) {
        if (sell <= 0 && buy <= 0) return "Set at least one price.";
        if (sell > 0 && buy > sell) return "You would pay more for it than you ask, so anyone could empty your wallet.";
        return null;
    }
}
