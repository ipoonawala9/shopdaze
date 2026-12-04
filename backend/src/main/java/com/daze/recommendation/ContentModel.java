package com.daze.recommendation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;

/**
 * Content similarity: each product becomes a vector of blocks (category, colours, patterns, price band and TF-IDF over
 * its words), each block unit-length and weighted, the whole vector unit-length. Cosine between vectors is the score.
 */
final class ContentModel {

    static final double W_CATEGORY = 1.0, W_COLOURS = 0.8, W_PATTERNS = 0.8, W_PRICE = 0.4, W_WORDS = 1.0;
    private static final List<String> BANDS = List.of("LOW", "MID", "HIGH");

    private ContentModel() {}

    static Map<UUID, double[]> vectors(List<ProductFeatures> products) {
        List<String> categories = vocabulary(products, p -> List.of(p.category()));
        List<String> colours = vocabulary(products, ProductFeatures::colourFamilies);
        List<String> patterns = vocabulary(products, ProductFeatures::patternTags);
        List<String> words = vocabulary(products, ProductFeatures::words);
        Map<String, Integer> df = new HashMap<>();
        for (ProductFeatures p : products) {
            for (String w : new TreeSet<>(p.words())) {
                df.merge(w, 1, Integer::sum);
            }
        }
        int n = products.size();
        Map<UUID, double[]> out = new LinkedHashMap<>();
        for (ProductFeatures p : products) {
            double[] tfidf = new double[words.size()];
            Map<String, Integer> tf = new HashMap<>();
            p.words().forEach(w -> tf.merge(w, 1, Integer::sum));
            tf.forEach((w, count) -> tfidf[words.indexOf(w)] =
                    (1 + Math.log(count)) * (Math.log((1.0 + n) / (1.0 + df.get(w))) + 1));
            double[] v = concat(
                    block(hot(categories, List.of(p.category())), W_CATEGORY),
                    block(hot(colours, p.colourFamilies()), W_COLOURS),
                    block(hot(patterns, p.patternTags()), W_PATTERNS),
                    block(hot(BANDS, List.of(p.priceBand())), W_PRICE),
                    block(tfidf, W_WORDS));
            out.put(p.id(), Vectors.normalise(v));
        }
        return out;
    }

    /** Each product's {@code k} nearest others by cosine, best first; only positive scores. */
    static Map<UUID, List<Scored>> similar(Map<UUID, double[]> vectors, int k) {
        Map<UUID, List<Scored>> out = new LinkedHashMap<>();
        for (var a : vectors.entrySet()) {
            List<Scored> scored = new ArrayList<>();
            for (var b : vectors.entrySet()) {
                if (a.getKey().equals(b.getKey())) {
                    continue;
                }
                double s = Vectors.cosine(a.getValue(), b.getValue());
                if (s > 1e-9) {
                    scored.add(new Scored(b.getKey(), s));
                }
            }
            out.put(a.getKey(), top(scored, k));
        }
        return out;
    }

    /** Best first, ties broken by id so results are stable. */
    static List<Scored> top(List<Scored> scored, int k) {
        return scored.stream()
                .sorted(Comparator.comparingDouble(Scored::score).reversed().thenComparing(Scored::id))
                .limit(k).toList();
    }

    private static List<String> vocabulary(List<ProductFeatures> products, Function<ProductFeatures, List<String>> terms) {
        TreeSet<String> all = new TreeSet<>();
        products.forEach(p -> all.addAll(terms.apply(p)));
        return new ArrayList<>(all);
    }

    private static double[] hot(List<String> vocabulary, List<String> present) {
        double[] v = new double[vocabulary.size()];
        for (String t : present) {
            int i = vocabulary.indexOf(t);
            if (i >= 0) {
                v[i] = 1;
            }
        }
        return v;
    }

    private static double[] block(double[] v, double weight) {
        Vectors.normalise(v);
        for (int i = 0; i < v.length; i++) {
            v[i] *= weight;
        }
        return v;
    }

    private static double[] concat(double[]... blocks) {
        int len = 0;
        for (double[] b : blocks) {
            len += b.length;
        }
        double[] out = new double[len];
        int at = 0;
        for (double[] b : blocks) {
            System.arraycopy(b, 0, out, at, b.length);
            at += b.length;
        }
        return out;
    }
}
