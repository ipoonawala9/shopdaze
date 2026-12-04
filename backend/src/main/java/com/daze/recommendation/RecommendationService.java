package com.daze.recommendation;

import com.daze.catalog.ProductSearchRepository;
import com.daze.catalog.dto.ProductCard;
import com.daze.common.NotFoundException;
import com.daze.recommendation.dto.ForYou;
import com.daze.recommendation.dto.ProductRecommendations;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Serves the recommendation rows from the precomputed scores. Only ACTIVE pieces, never the piece itself. */
@Service
public class RecommendationService {

    static final int LOOK = 4, MORE = 8, FOR_YOU = 8, MAX_RECENT = 12;
    static final Duration HISTORY = Duration.ofDays(30);
    static final String PICKED = "picked for you", BESTSELLERS = "bestsellers";

    /** How much each signal counts; the learned ones grow with the data behind them. */
    record Weights(double content, double coPurchase, double learned) {}

    private final JdbcClient jdbc;
    private final ProductSearchRepository cards;
    private final Clock clock;

    RecommendationService(JdbcClient jdbc, ProductSearchRepository cards, Clock clock) {
        this.jdbc = jdbc;
        this.cards = cards;
        this.clock = clock;
    }

    @Cacheable(cacheNames = "recommendations", key = "#slug")
    public ProductRecommendations forProduct(String slug) {
        UUID product = jdbc.sql("select id from products where slug = :slug and status = 'ACTIVE'").param("slug", slug)
                .query(UUID.class).optional().orElseThrow(() -> new NotFoundException("product not found"));

        List<UUID> lookIds = new ArrayList<>(jdbc.sql("select paired_product_id from product_pairings where product_id = :p order by sort_order")
                .param("p", product).query(UUID.class).list());
        lookIds.addAll(similar(product, "COMPLEMENT"));
        lookIds.remove(product);
        List<ProductCard> look = inStockFirst(cards.cardsByIds(lookIds), LOOK);

        Set<String> taken = new java.util.HashSet<>();
        look.forEach(c -> taken.add(c.slug()));
        Weights w = weights();
        Map<UUID, Double> blended = new HashMap<>();
        addScores(blended, product, "SIMILAR", w.content());
        addScores(blended, product, "ALSO_BOUGHT", w.coPurchase());
        addScores(blended, product, "LEARNED", w.learned());
        blended.remove(product);
        List<UUID> ranked = blended.entrySet().stream()
                .sorted(Map.Entry.<UUID, Double>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .map(Map.Entry::getKey).toList();
        List<ProductCard> more = inStockFirst(cards.cardsByIds(ranked).stream().filter(c -> !taken.contains(c.slug())).toList(), MORE);
        return new ProductRecommendations(look, more);
    }

    /** From what this browser viewed recently and, for a consenting signed-in shopper ({@code userId}), their own events and orders. */
    public ForYou forYou(List<String> recentSlugs, UUID userId) {
        List<String> recent = recentSlugs.stream().filter(s -> s.matches("[a-z0-9-]{1,120}")).distinct().limit(MAX_RECENT).toList();
        Set<UUID> inputs = new LinkedHashSet<>();
        if (!recent.isEmpty()) {
            inputs.addAll(jdbc.sql("select id from products where slug = any(:s) and status = 'ACTIVE'")
                    .param("s", recent.toArray(String[]::new)).query(UUID.class).list());
        }
        if (userId != null) {
            inputs.addAll(jdbc.sql("""
                            select e.product_id from events e join products p on p.id = e.product_id and p.status = 'ACTIVE'
                            where e.user_id = :u and e.created_at >= :since
                            union
                            select oi.product_id from orders o join order_items oi on oi.order_id = o.id
                            join products p on p.id = oi.product_id and p.status = 'ACTIVE'
                            where o.user_id = :u and o.kind = 'SALE' and o.status in ('PAID', 'REFUNDED')""")
                    .param("u", userId).param("since", Timestamp.from(clock.instant().minus(HISTORY)))
                    .query(UUID.class).list());
        }
        if (!inputs.isEmpty()) {
            // content covers every piece, new drops included; the learned model adds taste where it has a vector
            Weights w = weights();
            double total = w.content() + w.learned();
            Map<UUID, Double> blended = new HashMap<>();
            nearest(inputs, "CONTENT").forEach((id, score) -> blended.merge(id, score * w.content() / total, Double::sum));
            if (w.learned() > 0) {
                nearest(inputs, "LEARNED").forEach((id, score) -> blended.merge(id, score * w.learned() / total, Double::sum));
            }
            List<UUID> picked = blended.entrySet().stream()
                    .filter(e -> e.getValue() > 1e-9)
                    .sorted(Map.Entry.<UUID, Double>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                    .map(Map.Entry::getKey).toList();
            List<ProductCard> items = inStockFirst(cards.cardsByIds(picked), FOR_YOU);
            if (!items.isEmpty()) {
                return new ForYou(PICKED, items);
            }
        }
        List<UUID> best = jdbc.sql("""
                        select id from products where status = 'ACTIVE'
                        order by sold_count desc, featured_rank nulls last, created_at desc, slug limit 24""")
                .query(UUID.class).list().stream().filter(id -> !inputs.contains(id)).toList();
        return new ForYou(BESTSELLERS, inStockFirst(cards.cardsByIds(best), FOR_YOU));
    }

    /** Other products' cosine to the average of the inputs' vectors in {@code space}; empty if no input has one. */
    private Map<UUID, Double> nearest(Set<UUID> inputs, String space) {
        Map<UUID, double[]> vectors = new HashMap<>();
        jdbc.sql("""
                        select e.product_id, e.vector from product_embeddings e join products p on p.id = e.product_id and p.status = 'ACTIVE'
                        where e.space = :space""")
                .param("space", space)
                .query(rs -> {
                    Float[] v = (Float[]) rs.getArray("vector").getArray();
                    double[] d = new double[v.length];
                    for (int i = 0; i < v.length; i++) {
                        d[i] = v[i];
                    }
                    vectors.put(rs.getObject("product_id", UUID.class), d);
                });
        double[] mean = null;
        int n = 0;
        for (UUID id : inputs) {
            double[] v = vectors.get(id);
            if (v == null) {
                continue;
            }
            double[] unit = Vectors.normalise(v.clone());
            if (mean == null) {
                mean = new double[unit.length];
            }
            for (int i = 0; i < unit.length; i++) {
                mean[i] += unit[i];
            }
            n++;
        }
        if (n == 0) {
            return Map.of();
        }
        Map<UUID, Double> scores = new HashMap<>();
        for (Map.Entry<UUID, double[]> e : vectors.entrySet()) {
            if (!inputs.contains(e.getKey())) {
                scores.put(e.getKey(), Vectors.cosine(mean, e.getValue()));
            }
        }
        return scores;
    }

    /**
     * Content always counts; "customers also bought" fades in with the baskets behind it (full weight at 500), the
     * learned model with the shoppers it was evaluated on (full weight at 1,000), each at most 0.4.
     */
    Weights weights() {
        Integer baskets = jdbc.sql("""
                        select baskets from model_runs where status in ('PUBLISHED', 'KEPT')
                        order by started_at desc, id desc limit 1""")
                .query((rs, i) -> rs.getObject(1, Integer.class)).optional().orElse(null);
        Integer eligible = jdbc.sql("""
                        select eligible_actors from model_runs where status = 'PUBLISHED'
                        order by started_at desc, id desc limit 1""")
                .query((rs, i) -> rs.getObject(1, Integer.class)).optional().orElse(null);
        boolean learned = jdbc.sql("select exists (select 1 from product_similarity where kind = 'LEARNED')").query(Boolean.class).single();
        double co = Math.min(0.4, (baskets == null ? 0 : baskets) / 500.0);
        double ml = learned && eligible != null ? Math.min(0.4, eligible / 1000.0) : 0;
        return new Weights(1 - co - ml, co, ml);
    }

    private List<UUID> similar(UUID product, String kind) {
        return jdbc.sql("select similar_product_id from product_similarity where product_id = :p and kind = :k order by score desc, similar_product_id")
                .param("p", product).param("k", kind).query(UUID.class).list();
    }

    private void addScores(Map<UUID, Double> into, UUID product, String kind, double weight) {
        if (weight <= 0) {
            return;
        }
        jdbc.sql("select similar_product_id, score from product_similarity where product_id = :p and kind = :k")
                .param("p", product).param("k", kind)
                .query(rs -> {
                    into.merge(rs.getObject(1, UUID.class), weight * rs.getDouble(2), Double::sum);
                });
    }

    /** Keeps order, but pieces that are sold out in every size go after the rest. */
    private static List<ProductCard> inStockFirst(List<ProductCard> list, int limit) {
        return Stream.concat(list.stream().filter(c -> !c.soldOut()), list.stream().filter(ProductCard::soldOut))
                .limit(limit).toList();
    }
}
