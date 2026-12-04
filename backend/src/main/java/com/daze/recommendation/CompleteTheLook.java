package com.daze.recommendation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * "complete the look": pieces from the complementary category (tops with bottoms), ranked by how well the colours
 * go together and how alike the pieces are otherwise. Sets and dresses are whole outfits and get none for now.
 */
final class CompleteTheLook {

    static final Map<String, String> COMPLEMENTS = Map.of("tops", "bottoms", "bottoms", "tops");
    static final Set<String> NEUTRALS = Set.of("white", "black", "cream", "beige", "grey", "denim");
    static final double W_HARMONY = 0.6, W_CONTENT = 0.4;

    private CompleteTheLook() {}

    static Map<UUID, List<Scored>> compute(List<ProductFeatures> products, Map<UUID, double[]> vectors, int k) {
        Map<UUID, List<Scored>> out = new LinkedHashMap<>();
        for (ProductFeatures a : products) {
            String wanted = COMPLEMENTS.get(a.category());
            if (wanted == null) {
                continue;
            }
            List<Scored> scored = new ArrayList<>();
            for (ProductFeatures b : products) {
                if (b.category().equals(wanted)) {
                    double content = Math.max(0, Vectors.cosine(vectors.get(a.id()), vectors.get(b.id())));
                    scored.add(new Scored(b.id(), W_HARMONY * harmony(a, b) + W_CONTENT * content));
                }
            }
            out.put(a.id(), ContentModel.top(scored, k));
        }
        return out;
    }

    /** 1.0 when they share a colour family, 0.8 when either is a neutral, 0.5 otherwise. */
    static double harmony(ProductFeatures a, ProductFeatures b) {
        Set<String> shared = new HashSet<>(a.colourFamilies());
        shared.retainAll(b.colourFamilies());
        if (!shared.isEmpty()) {
            return 1.0;
        }
        boolean neutral = a.colourFamilies().stream().anyMatch(NEUTRALS::contains)
                || b.colourFamilies().stream().anyMatch(NEUTRALS::contains);
        return neutral ? 0.8 : 0.5;
    }
}
