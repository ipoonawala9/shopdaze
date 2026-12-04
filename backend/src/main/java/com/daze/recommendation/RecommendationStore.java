package com.daze.recommendation;

import com.daze.catalog.CatalogService;
import com.daze.storefront.StorefrontRevalidator;
import java.sql.Array;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Reads model inputs and swaps model outputs in, one transaction per publish. */
@Component
public class RecommendationStore {

    private final JdbcClient jdbc;
    private final JdbcTemplate template;
    private final TransactionTemplate tx;
    private final CatalogService catalog;
    private final StorefrontRevalidator revalidator;

    RecommendationStore(JdbcClient jdbc, JdbcTemplate template, TransactionTemplate tx, CatalogService catalog,
            StorefrontRevalidator revalidator) {
        this.jdbc = jdbc;
        this.template = template;
        this.tx = tx;
        this.catalog = catalog;
        this.revalidator = revalidator;
    }

    /** Features of every ACTIVE product, priced as shoppers see it. */
    public List<ProductFeatures> activeFeatures() {
        return jdbc.sql("""
                        select p.id, c.slug as category, p.colour_families, p.pattern_tags, pp.price_paise,
                               p.name, coalesce(p.nickname, '') as nickname, p.description
                        from products p
                        join categories c on c.id = p.category_id
                        join product_prices pp on pp.product_id = p.id
                        where p.status = 'ACTIVE'
                        order by p.id""")
                .query((rs, i) -> new ProductFeatures(
                        rs.getObject("id", UUID.class),
                        rs.getString("category"),
                        strings(rs.getArray("colour_families")),
                        strings(rs.getArray("pattern_tags")),
                        ProductFeatures.priceBand(rs.getLong("price_paise")),
                        ProductFeatures.words(rs.getString("name") + " " + rs.getString("nickname") + " " + rs.getString("description"))))
                .list();
    }

    /**
     * Replaces every kind and space given (kinds or spaces not named are left alone), in one transaction, then
     * refreshes the catalogue cache and the storefront.
     */
    public void publish(Map<String, Map<UUID, List<Scored>>> similarities, Map<String, Map<UUID, double[]>> embeddings) {
        tx.executeWithoutResult(status -> {
            Set<UUID> alive = lockProducts(similarities, embeddings);
            similarities.forEach((kind, byProduct) -> {
                jdbc.sql("delete from product_similarity where kind = :kind").param("kind", kind).update();
                List<Object[]> rows = byProduct.entrySet().stream()
                        .filter(e -> alive.contains(e.getKey()))
                        .flatMap(e -> e.getValue().stream().filter(s -> alive.contains(s.id()))
                                .map(s -> new Object[] {e.getKey(), kind, s.id(), s.score()}))
                        .toList();
                template.batchUpdate("""
                        insert into product_similarity (product_id, kind, similar_product_id, score) values (?, ?, ?, ?)
                        on conflict do nothing""", rows);
            });
            embeddings.forEach((space, byProduct) -> {
                jdbc.sql("delete from product_embeddings where space = :space").param("space", space).update();
                List<Object[]> rows = byProduct.entrySet().stream()
                        .filter(e -> alive.contains(e.getKey()))
                        .map(e -> new Object[] {e.getKey(), space, toFloats(e.getValue())})
                        .toList();
                template.batchUpdate("insert into product_embeddings (product_id, space, vector) values (?, ?, ?::real[])", rows);
            });
        });
        catalog.evictAll();
        revalidator.revalidate("catalog");
    }

    /**
     * Key-share locks every product the rows mention, in id order, before touching the tables: a product being deleted
     * meanwhile then either waits for this publish or is already gone (and its rows are skipped), never a deadlock.
     */
    private Set<UUID> lockProducts(Map<String, Map<UUID, List<Scored>>> similarities, Map<String, Map<UUID, double[]>> embeddings) {
        Set<UUID> ids = new HashSet<>();
        similarities.values().forEach(m -> m.forEach((id, list) -> {
            ids.add(id);
            list.forEach(s -> ids.add(s.id()));
        }));
        embeddings.values().forEach(m -> ids.addAll(m.keySet()));
        if (ids.isEmpty()) {
            return ids;
        }
        return new HashSet<>(jdbc.sql("select id from products where id = any(:ids) order by id for key share")
                .param("ids", ids.toArray(UUID[]::new)).query(UUID.class).list());
    }

    private static String toFloats(double[] v) {
        StringBuilder sb = new StringBuilder("{");
        for (int i = 0; i < v.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append((float) v[i]);
        }
        return sb.append('}').toString();
    }

    private static List<String> strings(Array array) throws java.sql.SQLException {
        return array == null ? List.of() : Arrays.asList((String[]) array.getArray());
    }
}
