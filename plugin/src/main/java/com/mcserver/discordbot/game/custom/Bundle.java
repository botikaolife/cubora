package com.mcserver.discordbot.game.custom;

import com.mcserver.discordbot.game.progress.RewardSpec;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Rewards that are given together, from {@code custom/bundles.yml}. */
public record Bundle(String id, String name, List<RewardSpec> rewards) {

    public static final int MAX = 20;

    public static Bundle parse(String id, ConfigurationSection s, Predicate<String> isItem) {
        List<RewardSpec> all = new ArrayList<>();
        for (String line : Fields.lines(s, "rewards")) {
            RewardSpec r = RewardSpec.parse(line.strip().split("\\s+"), 0, isItem);
            if (r == null) throw new IllegalArgumentException("\"" + line + "\" is not a reward. Use MONEY 100, ITEM DIAMOND 3, KEY common 1 or XP 50");
            all.add(r);
        }
        if (all.size() > MAX) throw new IllegalArgumentException("it can have at most " + MAX + " rewards");
        return new Bundle(id, s.getString("name", id).strip(), merge(all));
    }

    /** Adds up equal rewards, because each reward is only paid once per run. */
    static List<RewardSpec> merge(List<RewardSpec> all) {
        List<RewardSpec> out = new ArrayList<>();
        for (RewardSpec r : all) {
            int same = -1;
            for (int i = 0; i < out.size(); i++) if (out.get(i).type() == r.type() && out.get(i).target().equals(r.target())) same = i;
            if (same < 0) out.add(r);
            else out.set(same, new RewardSpec(r.type(), r.target(), out.get(same).amount() + r.amount()));
        }
        return List.copyOf(out);
    }
}
