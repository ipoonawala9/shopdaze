package com.daze.recommendation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** "customers also bought": Jaccard similarity between products over baskets (paid orders and bag-adding days). */
final class CoOccurrence {

    private CoOccurrence() {}

    /** {@code co(i,j) / (n_i + n_j − co(i,j))}; pairs seen together fewer than {@code minSupport} times are dropped. */
    static Map<UUID, List<Scored>> jaccard(List<Set<UUID>> baskets, int minSupport, int k) {
        Map<UUID, Integer> counts = new HashMap<>();
        Map<UUID, Map<UUID, Integer>> co = new HashMap<>();
        for (Set<UUID> basket : baskets) {
            for (UUID i : basket) {
                counts.merge(i, 1, Integer::sum);
                for (UUID j : basket) {
                    if (!i.equals(j)) {
                        co.computeIfAbsent(i, x -> new HashMap<>()).merge(j, 1, Integer::sum);
                    }
                }
            }
        }
        Map<UUID, List<Scored>> out = new LinkedHashMap<>();
        co.forEach((i, partners) -> {
            List<Scored> scored = new ArrayList<>();
            partners.forEach((j, together) -> {
                if (together >= minSupport) {
                    scored.add(new Scored(j, (double) together / (counts.get(i) + counts.get(j) - together)));
                }
            });
            if (!scored.isEmpty()) {
                out.put(i, ContentModel.top(scored, k));
            }
        });
        return out;
    }
}
