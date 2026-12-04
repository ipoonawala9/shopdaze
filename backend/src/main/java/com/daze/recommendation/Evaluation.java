package com.daze.recommendation;

import com.daze.recommendation.Interactions.Triple;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToDoubleFunction;

/**
 * Offline check before a learned model may replace the content one: hide each shopper's most recent piece, rank
 * everything they haven't seen, and count how often the hidden piece makes the top k.
 */
final class Evaluation {

    /** Actors need this many distinct pieces to be evaluated (and to count towards the publish rule). */
    static final int MIN_PIECES = 3;

    record Split(List<Triple> train, Map<String, UUID> heldOut) {}

    record Metrics(double precision, double recall) {}

    private Evaluation() {}

    static Split leaveLatestOut(List<Triple> triples) {
        Map<String, List<Triple>> byActor = new LinkedHashMap<>();
        triples.forEach(t -> byActor.computeIfAbsent(t.actor(), a -> new ArrayList<>()).add(t));
        Map<String, UUID> heldOut = new LinkedHashMap<>();
        List<Triple> train = new ArrayList<>();
        byActor.forEach((actor, list) -> {
            if (list.size() >= MIN_PIECES) {
                Triple latest = list.stream()
                        .max(Comparator.comparing(Triple::lastAt).thenComparing(Triple::productId)).orElseThrow();
                heldOut.put(actor, latest.productId());
                list.stream().filter(t -> t != latest).forEach(train::add);
            } else {
                train.addAll(list);
            }
        });
        return new Split(train, heldOut);
    }

    /** Precision and recall at k with one held-out piece per actor; actors with no ranking count as misses. */
    static Metrics precisionRecall(Map<String, List<UUID>> ranked, Map<String, UUID> heldOut, int k) {
        if (heldOut.isEmpty()) {
            return new Metrics(0, 0);
        }
        int hits = 0;
        for (var e : heldOut.entrySet()) {
            List<UUID> list = ranked.getOrDefault(e.getKey(), List.of());
            if (list.subList(0, Math.min(k, list.size())).contains(e.getValue())) {
                hits++;
            }
        }
        return new Metrics((double) hits / (k * heldOut.size()), (double) hits / heldOut.size());
    }

    /** The baseline: unseen candidates by summed content cosine to what the actor saw. */
    static Map<String, List<UUID>> contentRanking(List<Triple> train, Map<UUID, double[]> content, List<UUID> candidates) {
        Map<String, Set<UUID>> seen = seen(train);
        Map<String, List<UUID>> out = new HashMap<>();
        seen.forEach((actor, items) -> out.put(actor, rank(candidates, items, c -> {
            double[] cv = content.get(c);
            double s = 0;
            for (UUID i : items) {
                double[] iv = content.get(i);
                if (cv != null && iv != null) {
                    s += Vectors.cosine(cv, iv);
                }
            }
            return s;
        })));
        return out;
    }

    /** The learned model: unseen candidates by actor · product; products it never saw rank last. */
    static Map<String, List<UUID>> learnedRanking(List<Triple> train, Als.Model model, List<UUID> candidates) {
        Map<String, Set<UUID>> seen = seen(train);
        Map<UUID, double[]> items = model.items();
        Map<String, double[]> users = model.users();
        Map<String, List<UUID>> out = new HashMap<>();
        seen.forEach((actor, its) -> {
            double[] u = users.get(actor);
            out.put(actor, rank(candidates, its, c -> {
                double[] v = items.get(c);
                return u == null || v == null ? Double.NEGATIVE_INFINITY : Vectors.dot(u, v);
            }));
        });
        return out;
    }

    private static Map<String, Set<UUID>> seen(List<Triple> train) {
        Map<String, Set<UUID>> seen = new LinkedHashMap<>();
        train.forEach(t -> seen.computeIfAbsent(t.actor(), a -> new HashSet<>()).add(t.productId()));
        return seen;
    }

    private static List<UUID> rank(List<UUID> candidates, Set<UUID> exclude, ToDoubleFunction<UUID> score) {
        return candidates.stream().filter(c -> !exclude.contains(c))
                .sorted(Comparator.comparingDouble(score).reversed().thenComparing(c -> c))
                .toList();
    }
}
