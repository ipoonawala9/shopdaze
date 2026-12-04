package com.daze.catalog;

import com.daze.catalog.dto.Facets;
import com.daze.catalog.dto.ProductCard;
import com.daze.catalog.dto.ProductPage;
import com.daze.catalog.dto.Suggestion;
import com.daze.common.TextSanitizer;
import com.daze.inventory.Availability;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Product listing and search over active products. Every user value is a bound parameter; the
 * SQL text is assembled only from fixed fragments.
 */
@Repository
public class ProductSearchRepository {

    static final double SIMILARITY = 0.35;
    private static final List<String> SIZE_ORDER = List.of("XS", "S", "M", "L");
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
    /** Products with their category and shopper price; every query below reads prices from {@link PriceRules}. */
    private static final String FROM = " from products p join categories c on c.id = p.category_id" + PriceRules.JOIN;
    private static final String HAYSTACK = "lower(p.name || ' ' || coalesce(p.nickname, ''))";
    private static final String CARD_COLUMNS = "p.slug, p.name, p.colour_label, p.mrp_paise, " + PriceRules.PRICE + " as price_paise, " + """
            (select i.url from product_images i where i.product_id = p.id and i.kind = 'IMAGE' order by i.sort_order, i.id limit 1) as image,
            (select i.url from product_images i where i.product_id = p.id and i.kind = 'IMAGE' order by i.sort_order, i.id offset 1 limit 1) as hover_image,
            array(select i.url from product_images i where i.product_id = p.id and i.kind = 'IMAGE' order by i.sort_order, i.id limit 6) as photos,
            not exists (select 1 from product_variants v where v.product_id = p.id and """ + Availability.of("v") + """
             > 0) as sold_out""";

    private final JdbcClient jdbc;
    private final java.time.Clock clock;

    public ProductSearchRepository(JdbcClient jdbc, java.time.Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public ProductPage search(ProductQuery query) {
        Map<String, Object> params = new HashMap<>();
        params.put("now", java.sql.Timestamp.from(clock.instant()));
        String base = baseWhere(query, params);
        String filtered = base + facetFilters(query, params);

        long total = jdbc.sql("select count(*)" + FROM + "where " + filtered)
                .params(params).query(Long.class).single();

        String rank = query.q() == null ? "0"
                : "ts_rank(p.search_vector, websearch_to_tsquery('english', :q)) + word_similarity(lower(:q), " + HAYSTACK + ")";
        params.put("limit", query.pageSize());
        params.put("offset", (long) query.page() * query.pageSize());
        List<ProductCard> items = jdbc.sql("select " + CARD_COLUMNS + ", " + rank + " as rank"
                        + FROM + "where " + filtered
                        + " order by " + orderBy(query) + " limit :limit offset :offset")
                .params(params)
                .query((rs, i) -> card(rs.getString("slug"), rs.getString("name"), rs.getString("colour_label"),
                        rs.getLong("mrp_paise"), rs.getLong("price_paise"), rs.getString("image"),
                        rs.getString("hover_image"), rs.getBoolean("sold_out"), List.of((String[]) rs.getArray("photos").getArray())))
                .list();

        return new ProductPage(items, total, query.page(), query.pageSize(), facets(base, params));
    }

    /** Cards for ACTIVE products among {@code ids}, in the order given; others are left out. */
    public List<ProductCard> cardsByIds(List<java.util.UUID> ids) {
        return cardsWhere("p.id = any(:keys)", ids.toArray(java.util.UUID[]::new), ids, "id");
    }

    /** Cards for ACTIVE products among {@code slugs}, in the order given; others are left out. */
    public List<ProductCard> cardsBySlugs(List<String> slugs) {
        return cardsWhere("p.slug = any(:keys)", slugs.toArray(String[]::new), slugs, "slug");
    }

    private <K> List<ProductCard> cardsWhere(String match, Object[] keys, List<K> order, String keyColumn) {
        if (order.isEmpty()) {
            return List.of();
        }
        Map<Object, ProductCard> byKey = new HashMap<>();
        jdbc.sql("select p." + keyColumn + " as key, " + CARD_COLUMNS + FROM + "where p.status = 'ACTIVE' and " + match)
                .param("keys", keys).param("now", java.sql.Timestamp.from(clock.instant()))
                .query(rs -> {
                    byKey.put(rs.getObject("key"), card(rs.getString("slug"), rs.getString("name"), rs.getString("colour_label"),
                            rs.getLong("mrp_paise"), rs.getLong("price_paise"), rs.getString("image"),
                            rs.getString("hover_image"), rs.getBoolean("sold_out"), List.of((String[]) rs.getArray("photos").getArray())));
                });
        return order.stream().distinct().map(byKey::get).filter(java.util.Objects::nonNull).toList();
    }

    public List<Suggestion> suggest(String rawQuery, int limit) {
        String q = rawQuery == null ? "" : TextSanitizer.stripControl(rawQuery).strip();
        if (q.codePointCount(0, q.length()) < 2) {
            return List.of();
        }
        if (q.length() > ProductQuery.MAX_QUERY_LENGTH) {
            q = q.substring(0, ProductQuery.MAX_QUERY_LENGTH);
        }
        Map<String, Object> params = new HashMap<>();
        params.put("q", q);
        params.put("limit", limit);
        params.put("now", java.sql.Timestamp.from(clock.instant()));
        String prefix = prefixQuery(q);
        String match = "word_similarity(lower(:q), " + HAYSTACK + ") > " + SIMILARITY;
        String rank = "word_similarity(lower(:q), " + HAYSTACK + ")";
        if (prefix != null) {
            params.put("pq", prefix);
            match = "(" + match + " or p.search_vector @@ to_tsquery('simple', :pq))";
            rank += " + ts_rank(p.search_vector, to_tsquery('simple', :pq))";
        }
        return jdbc.sql("select p.slug, p.name, " + PriceRules.PRICE + " as price_paise,"
                        + " (select i.url from product_images i where i.product_id = p.id and i.kind = 'IMAGE' order by i.sort_order limit 1) as image"
                        + " from products p" + PriceRules.JOIN + "where p.status = 'ACTIVE' and " + match
                        + " order by " + rank + " desc, p.featured_rank nulls last, p.slug limit :limit")
                .params(params)
                .query((rs, i) -> new Suggestion(rs.getString("slug"), rs.getString("name"), rs.getString("image"),
                        rs.getLong("price_paise")))
                .list();
    }

    /** "lem dr" -> "lem:* & dr:*". Only letters and digits survive, so the tsquery can't be malformed. */
    static String prefixQuery(String q) {
        List<String> words = new ArrayList<>();
        Matcher m = WORD.matcher(q.toLowerCase(Locale.ROOT));
        while (m.find() && words.size() < 5) {
            words.add(m.group() + ":*");
        }
        return words.isEmpty() ? null : String.join(" & ", words);
    }

    private static ProductCard card(String slug, String name, String colour, long mrp, long sale, String image,
            String hover, boolean soldOut, List<String> photos) {
        return new ProductCard(slug, name, colour, mrp, sale, ProductCard.discountPercent(mrp, sale), image, hover, soldOut, photos);
    }

    private static String baseWhere(ProductQuery query, Map<String, Object> params) {
        StringBuilder w = new StringBuilder("p.status = 'ACTIVE'");
        if (query.category() != null) {
            w.append(" and c.slug = :category");
            params.put("category", query.category());
        }
        if (query.collection() != null) {
            w.append(" and exists (select 1 from product_collections pc join collections co on co.id = pc.collection_id"
                    + " where pc.product_id = p.id and co.slug = :collection and co.state = 'LIVE')");
            params.put("collection", query.collection());
        }
        if (Boolean.TRUE.equals(query.onSale())) {
            w.append(" and ").append(PriceRules.PRICE).append(" < p.mrp_paise");
        }
        if (query.q() != null) {
            w.append(" and (p.search_vector @@ websearch_to_tsquery('english', :q) or word_similarity(lower(:q), ")
                    .append(HAYSTACK).append(") > ").append(SIMILARITY).append(")");
            params.put("q", query.q());
        }
        return w.toString();
    }

    private static String facetFilters(ProductQuery query, Map<String, Object> params) {
        StringBuilder w = new StringBuilder();
        if (!query.sizes().isEmpty()) {
            w.append(" and exists (select 1 from product_variants v where v.product_id = p.id and ")
                    .append(Availability.of("v")).append(" > 0 and v.size in (:sizes))");
            params.put("sizes", List.copyOf(query.sizes()));
        }
        if (!query.colours().isEmpty()) {
            w.append(" and p.colour_families && array[:colours]::text[]");
            params.put("colours", List.copyOf(query.colours()));
        }
        if (query.minPrice() != null) {
            w.append(" and ").append(PriceRules.PRICE).append(" >= :minPrice");
            params.put("minPrice", query.minPrice());
        }
        if (query.maxPrice() != null) {
            w.append(" and ").append(PriceRules.PRICE).append(" <= :maxPrice");
            params.put("maxPrice", query.maxPrice());
        }
        return w.toString();
    }

    private static String orderBy(ProductQuery query) {
        ProductSort sort = query.sort();
        if (sort == null) {
            sort = query.q() == null ? ProductSort.FEATURED : null;
        }
        String primary = sort == null ? "rank desc"
                : switch (sort) {
                    case FEATURED -> "p.featured desc, p.featured_rank nulls last, p.created_at desc";
                    case NEWEST -> "p.created_at desc";
                    case PRICE_ASC -> PriceRules.PRICE + " asc";
                    case PRICE_DESC -> PriceRules.PRICE + " desc";
                    case BESTSELLING -> "p.sold_count desc, p.featured_rank nulls last";
                };
        return primary + ", p.slug";
    }

    private Facets facets(String base, Map<String, Object> params) {
        String from = FROM + "where " + base;
        List<String> sizes = jdbc.sql("select distinct v.size" + FROM + "join product_variants v on v.product_id = p.id"
                        + " where " + base + " and " + Availability.of("v") + " > 0")
                .params(params).query(String.class).list().stream()
                .sorted(Comparator.comparingInt(SIZE_ORDER::indexOf)).toList();
        List<String> colours = jdbc.sql("select distinct unnest(p.colour_families) as colour" + from + " order by colour")
                .params(params).query(String.class).list();
        long[] range = jdbc.sql("select coalesce(min(" + PriceRules.PRICE + "), 0) as lo, coalesce(max(" + PriceRules.PRICE + "), 0) as hi" + from)
                .params(params).query((rs, i) -> new long[] {rs.getLong("lo"), rs.getLong("hi")}).single();
        return new Facets(sizes, colours, range[0], range[1]);
    }
}
