package com.bitsson.gensokyou.ritual;

import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** World-independent minimum yields for unlocked offering-token pools. */
public final class RitualLootGuarantees {

    public static int minimumCount(int level) {
        return 1 << Math.clamp(level, 0, 2);
    }

    /** Returns only supplements; the supplied regular output remains untouched. */
    public static Map<Item, Integer> supplements(int level, Map<Item, Integer> produced,
                                                List<List<RitualLootTable.Weighted>> pools,
                                                RandomSource random) {
        Map<Item, Integer> current = new LinkedHashMap<>(produced);
        Map<Item, Integer> added = new LinkedHashMap<>();
        int minimum = minimumCount(level);
        for (List<RitualLootTable.Weighted> entries : pools) {
            Map<Item, Double> weights = new LinkedHashMap<>();
            for (RitualLootTable.Weighted entry : entries) {
                if (entry.weight() > 0.0D) {
                    weights.merge(entry.item(), entry.weight(), Double::sum);
                }
            }
            long existing = 0;
            for (Item item : weights.keySet()) {
                existing += current.getOrDefault(item, 0);
            }
            if (weights.isEmpty() || existing >= minimum) {
                continue;
            }
            List<RitualLootTable.Weighted> pool = weights.entrySet().stream()
                    .map(entry -> new RitualLootTable.Weighted(entry.getKey(), entry.getValue()))
                    .toList();
            RitualLootTable.rollMany(pool, (int) (minimum - existing), random)
                    .forEach((item, count) -> {
                        current.merge(item, count, Integer::sum);
                        added.merge(item, count, Integer::sum);
                    });
        }
        return added;
    }

    private RitualLootGuarantees() {}
}
