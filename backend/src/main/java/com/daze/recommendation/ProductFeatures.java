package com.daze.recommendation;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** What the content model knows about an ACTIVE product. */
public record ProductFeatures(UUID id, String category, List<String> colourFamilies, List<String> patternTags,
        String priceBand, List<String> words) {

    /** Shopper price bands: under ₹1,000, ₹1,000–₹2,000, over ₹2,000. */
    static String priceBand(long pricePaise) {
        if (pricePaise < 100_000) {
            return "LOW";
        }
        return pricePaise <= 200_000 ? "MID" : "HIGH";
    }

    /** Lowercased letter-only words of 3+ letters, minus common English words. Order kept, repeats kept. */
    static List<String> words(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) {
            return out;
        }
        for (String w : text.toLowerCase(Locale.ROOT).split("[^a-z]+")) {
            if (w.length() >= 3 && !STOPWORDS.contains(w)) {
                out.add(w);
            }
        }
        return out;
    }

    private static final Set<String> STOPWORDS = Set.of(
            "the", "and", "for", "with", "you", "your", "are", "this", "that", "from", "into", "our", "its",
            "was", "were", "has", "have", "had", "but", "not", "all", "any", "can", "will", "just", "more", "most",
            "very", "too", "out", "about", "over", "when", "what", "who", "how", "why", "which", "while",
            "these", "those", "them", "they", "their", "there", "here", "then", "than", "also", "each", "every", "some",
            "such", "own", "same", "few", "both", "only", "off", "yet", "may", "might", "must", "would", "could",
            "should", "being", "been", "his", "her", "hers", "him", "she", "one", "two", "via", "per", "ever",
            "let", "lets", "get", "got", "brings", "bring", "together", "little", "make", "makes");
}
