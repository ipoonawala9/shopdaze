package com.daze.admin.catalog;

import com.daze.admin.catalog.dto.AdminProductRow;
import com.daze.admin.catalog.dto.AdminProductView;
import com.daze.admin.catalog.dto.CatalogOptions;
import com.daze.admin.catalog.dto.ImageView;
import com.daze.admin.catalog.dto.ProductForm;
import com.daze.admin.catalog.dto.VariantView;
import com.daze.audit.AuditService;
import com.daze.catalog.CatalogService;
import com.daze.common.BadRequestException;
import com.daze.common.ConflictException;
import com.daze.common.LikeEscape;
import com.daze.common.NotFoundException;
import com.daze.common.PageResult;
import com.daze.recommendation.RecommendationIndex;
import com.daze.storefront.StorefrontRevalidator;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Admin writes to products and stock. Each write and its audit row commit together; the in-memory catalogue cache is
 * cleared and the storefront told afterwards, outside the transaction.
 */
@Service
public class ProductAdminService {

    static final int PAGE_SIZE = 25;
    static final String SLUG_TAKEN = "another product already uses this link";
    static final String STALE = "this product changed since you opened it — reload to see the latest";
    static final String SLUG_LOCKED = "the link can't change once a product has been published";
    static final String NEEDS_PHOTO = "add at least one photo before publishing";
    private static final String NOT_FOUND = "product not found";
    private static final Pattern TAG = Pattern.compile("^[a-z-]{2,20}$");
    private static final Pattern HSN = Pattern.compile("^\\d{4,8}$");
    private static final Set<String> STATUSES = Set.of("DRAFT", "ACTIVE", "ARCHIVED");
    private static final List<String> SIZES = List.of("XS", "S", "M", "L");

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final AuditService audit;
    private final CatalogService catalog;
    private final StorefrontRevalidator revalidator;
    private final RecommendationIndex recommendations;
    private final Clock clock;

    ProductAdminService(JdbcClient jdbc, TransactionTemplate tx, AuditService audit, CatalogService catalog,
            StorefrontRevalidator revalidator, RecommendationIndex recommendations, Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.audit = audit;
        this.catalog = catalog;
        this.revalidator = revalidator;
        this.recommendations = recommendations;
        this.clock = clock;
    }

    /** A validated form; {@code slug} is null when the admin left it blank. */
    private record Clean(String name, String slug, String nickname, String description, String fabricCare, String sizeFit,
            String colourLabel, List<String> colourFamilies, List<String> patternTags, UUID categoryId,
            List<UUID> collectionIds, long mrp, long sale, int weight, String hsn, boolean featured, Integer rank) {}

    // ---- reads ----

    public PageResult<AdminProductRow> list(String q, String status, int page) {
        String term = q == null ? "" : q.trim();
        String st = status == null || status.isBlank() ? null : status.trim().toUpperCase(java.util.Locale.ROOT);
        if (st != null && !STATUSES.contains(st)) {
            throw new BadRequestException("status must be DRAFT, ACTIVE or ARCHIVED");
        }
        int pageNo = Math.max(page, 0);
        StringBuilder where = new StringBuilder(" where true");
        Map<String, Object> params = new LinkedHashMap<>();
        if (st != null) {
            where.append(" and p.status = :status");
            params.put("status", st);
        }
        if (!term.isEmpty()) {
            where.append(" and (p.name ilike :q escape '\\' or coalesce(p.nickname, '') ilike :q escape '\\' or p.slug ilike :q escape '\\')");
            params.put("q", LikeEscape.contains(term));
        }
        var count = jdbc.sql("select count(*) from products p" + where);
        params.forEach(count::param);
        long total = count.query(Long.class).single();

        var rows = jdbc.sql("""
                select p.id, p.slug, p.name, p.status, p.sale_price_paise, pp.price_paise, p.mrp_paise, p.updated_at,
                       coalesce((select sum(v.stock) from product_variants v where v.product_id = p.id), 0) as stock_total,
                       (select i.url from product_images i where i.product_id = p.id and i.kind = 'IMAGE' order by i.sort_order, i.id limit 1) as image_url
                from products p join product_prices pp on pp.product_id = p.id""" + where
                + " order by p.updated_at desc, p.id limit :limit offset :offset");
        params.forEach(rows::param);
        List<AdminProductRow> items = rows.param("limit", PAGE_SIZE).param("offset", (long) pageNo * PAGE_SIZE)
                .query((rs, i) -> new AdminProductRow(rs.getObject("id", UUID.class), rs.getString("slug"), rs.getString("name"),
                        rs.getString("status"), rs.getLong("sale_price_paise"), rs.getLong("price_paise"), rs.getLong("mrp_paise"),
                        rs.getInt("stock_total"),
                        rs.getString("image_url"), rs.getTimestamp("updated_at").toInstant()))
                .list();
        return new PageResult<>(items, pageNo, PAGE_SIZE, total);
    }

    public AdminProductView get(UUID id) {
        return load(id);
    }

    public CatalogOptions options() {
        return new CatalogOptions(
                jdbc.sql("select id, slug, name from categories order by sort_order, slug")
                        .query((rs, i) -> new CatalogOptions.Option(rs.getObject("id", UUID.class), rs.getString("slug"), rs.getString("name")))
                        .list(),
                jdbc.sql("select id, slug, name from collections order by sort_order, slug")
                        .query((rs, i) -> new CatalogOptions.Option(rs.getObject("id", UUID.class), rs.getString("slug"), rs.getString("name")))
                        .list());
    }

    // ---- writes ----

    public AdminProductView create(UUID actor, ProductForm form) {
        Clean c = validate(form, true);
        AdminProductView view;
        try {
            view = tx.execute(status -> {
                if (slugTaken(c.slug(), null)) {
                    throw new ConflictException(SLUG_TAKEN);
                }
                UUID id = jdbc.sql("""
                                insert into products (slug, name, nickname, description, fabric_care, size_fit, colour_label,
                                  colour_families, pattern_tags, category_id, mrp_paise, sale_price_paise, status, featured,
                                  featured_rank, weight_grams, hsn_code)
                                values (:slug, :name, :nickname, :description, :care, :fit, :colour, cast(:families as text[]),
                                  cast(:tags as text[]), :category, :mrp, :sale, 'DRAFT', :featured, :rank, :weight, :hsn)
                                returning id""")
                        .param("slug", c.slug()).param("name", c.name()).param("nickname", c.nickname())
                        .param("description", c.description()).param("care", c.fabricCare()).param("fit", c.sizeFit())
                        .param("colour", c.colourLabel()).param("families", c.colourFamilies().toArray(new String[0]))
                        .param("tags", c.patternTags().toArray(new String[0])).param("category", c.categoryId())
                        .param("mrp", c.mrp()).param("sale", c.sale()).param("featured", c.featured()).param("rank", c.rank())
                        .param("weight", c.weight()).param("hsn", c.hsn())
                        .query(UUID.class).single();
                for (String size : SIZES) {
                    jdbc.sql("insert into product_variants (product_id, size, sku) values (:p, :size, 'DZ-' || upper(replace(:slug, '-', '')) || '-' || :size)")
                            .param("p", id).param("size", size).param("slug", c.slug()).update();
                }
                replaceCollections(id, c.collectionIds());
                AdminProductView created = load(id);
                audit.record(actor, AuditService.Actions.PRODUCT_CREATED, "product", id.toString(), null, snapshot(created));
                return created;
            });
        } catch (DuplicateKeyException e) {
            throw new ConflictException(SLUG_TAKEN);
        }
        published();
        return view;
    }

    public AdminProductView update(UUID actor, UUID id, ProductForm form) {
        Clean c = validate(form, false);
        if (form.expectedUpdatedAt() == null) {
            throw new BadRequestException("reload this product and try again");
        }
        AdminProductView view;
        try {
            view = tx.execute(status -> {
                Locked cur = lock(id);
                if (!cur.updatedAt().equals(form.expectedUpdatedAt().truncatedTo(ChronoUnit.MICROS))) {
                    throw new ConflictException(STALE);
                }
                String slug = c.slug() == null ? cur.slug() : c.slug();
                if (!slug.equals(cur.slug())) {
                    if (cur.firstPublishedAt() != null) {
                        throw new ConflictException(SLUG_LOCKED);
                    }
                    if (slugTaken(slug, id)) {
                        throw new ConflictException(SLUG_TAKEN);
                    }
                }
                AdminProductView before = load(id);
                jdbc.sql("""
                                update products set slug = :slug, name = :name, nickname = :nickname, description = :description,
                                  fabric_care = :care, size_fit = :fit, colour_label = :colour,
                                  colour_families = cast(:families as text[]), pattern_tags = cast(:tags as text[]),
                                  category_id = :category, mrp_paise = :mrp, sale_price_paise = :sale, featured = :featured,
                                  featured_rank = :rank, weight_grams = :weight, hsn_code = :hsn, updated_at = now()
                                where id = :id""")
                        .param("slug", slug).param("name", c.name()).param("nickname", c.nickname())
                        .param("description", c.description()).param("care", c.fabricCare()).param("fit", c.sizeFit())
                        .param("colour", c.colourLabel()).param("families", c.colourFamilies().toArray(new String[0]))
                        .param("tags", c.patternTags().toArray(new String[0])).param("category", c.categoryId())
                        .param("mrp", c.mrp()).param("sale", c.sale()).param("featured", c.featured()).param("rank", c.rank())
                        .param("weight", c.weight()).param("hsn", c.hsn()).param("id", id).update();
                replaceCollections(id, c.collectionIds());
                AdminProductView after = load(id);
                audit.record(actor, AuditService.Actions.PRODUCT_UPDATED, "product", id.toString(), snapshot(before), snapshot(after));
                return after;
            });
        } catch (DuplicateKeyException e) {
            throw new ConflictException(SLUG_TAKEN);
        }
        published();
        return view;
    }

    public AdminProductView setStatus(UUID actor, UUID id, String requested, Instant expectedUpdatedAt) {
        String target = requested == null ? "" : requested.trim().toUpperCase(java.util.Locale.ROOT);
        if (!STATUSES.contains(target)) {
            throw new BadRequestException("status must be DRAFT, ACTIVE or ARCHIVED");
        }
        if (expectedUpdatedAt == null) {
            throw new BadRequestException("reload this product and try again");
        }
        AdminProductView view = tx.execute(status -> {
            if (!lock(id).updatedAt().equals(expectedUpdatedAt.truncatedTo(ChronoUnit.MICROS))) {
                throw new ConflictException(STALE);
            }
            if (target.equals("ACTIVE")) {
                long images = jdbc.sql("select count(*) from product_images where product_id = :id and kind = 'IMAGE'").param("id", id).query(Long.class).single();
                if (images == 0) {
                    throw new ConflictException(NEEDS_PHOTO);
                }
            }
            AdminProductView before = load(id);
            jdbc.sql("""
                            update products set status = :status, updated_at = now(),
                              first_published_at = case when :status = 'ACTIVE' then coalesce(first_published_at, now()) else first_published_at end
                            where id = :id""")
                    .param("status", target).param("id", id).update();
            AdminProductView after = load(id);
            audit.record(actor, AuditService.Actions.PRODUCT_STATUS_CHANGED, "product", id.toString(),
                    statusSnapshot(before), statusSnapshot(after));
            return after;
        });
        published();
        return view;
    }

    public VariantView setStock(UUID actor, UUID variantId, int expected, int stock) {
        if (stock < 0 || stock > 9999) {
            FormErrors.Collector errors = new FormErrors.Collector();
            errors.add("stock", "stock must be between 0 and 9999");
            errors.throwIfAny();
        }
        VariantView view = tx.execute(status -> {
            String sku = jdbc.sql("select sku from product_variants where id = :id").param("id", variantId).query(String.class).optional()
                    .orElseThrow(() -> new NotFoundException("size not found"));
            int changed = jdbc.sql("update product_variants set stock = :new, version = version + 1 where id = :id and stock = :expected")
                    .param("new", stock).param("id", variantId).param("expected", expected).update();
            if (changed == 0) {
                int current = jdbc.sql("select stock from product_variants where id = :id").param("id", variantId).query(Integer.class).single();
                throw new StockChangedException(current);
            }
            audit.record(actor, AuditService.Actions.STOCK_CHANGED, "variant", variantId.toString(),
                    Map.of("sku", sku, "stock", expected), Map.of("sku", sku, "stock", stock));
            return variant(variantId);
        });
        published();
        return view;
    }

    // ---- helpers ----

    /** After the commit: the in-memory cache first, then the storefront. */
    void published() {
        catalog.evictAll();
        revalidator.revalidate("catalog");
        recommendations.requestContentRebuild();
    }

    private record Locked(String slug, Instant updatedAt, Instant firstPublishedAt) {}

    private Locked lock(UUID id) {
        return jdbc.sql("select slug, updated_at, first_published_at from products where id = :id for update").param("id", id)
                .query((rs, i) -> new Locked(rs.getString("slug"), rs.getTimestamp("updated_at").toInstant(), instant(rs, "first_published_at")))
                .optional().orElseThrow(() -> new NotFoundException(NOT_FOUND));
    }

    private boolean slugTaken(String slug, UUID except) {
        return jdbc.sql("select count(*) from products where slug = :slug and (cast(:except as uuid) is null or id <> :except)")
                .param("slug", slug).param("except", except).query(Long.class).single() > 0;
    }

    private void replaceCollections(UUID productId, List<UUID> collectionIds) {
        jdbc.sql("delete from product_collections where product_id = :p").param("p", productId).update();
        for (UUID c : collectionIds) {
            jdbc.sql("insert into product_collections (product_id, collection_id) values (:p, :c)").param("p", productId).param("c", c).update();
        }
    }

    private AdminProductView load(UUID id) {
        record Row(UUID id, String name, String slug, String nickname, String description, String care, String fit, String colour,
                List<String> families, List<String> tags, UUID category, long mrp, long sale, int weight, String hsn,
                boolean featured, Integer rank, String status, Instant firstPublishedAt, Instant updatedAt) {}
        Row r = jdbc.sql("""
                        select id, name, slug, nickname, description, fabric_care, size_fit, colour_label, colour_families,
                               pattern_tags, category_id, mrp_paise, sale_price_paise, weight_grams, hsn_code, featured,
                               featured_rank, status, first_published_at, updated_at
                        from products where id = :id""")
                .param("id", id)
                .query((rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("slug"),
                        rs.getString("nickname"), rs.getString("description"), rs.getString("fabric_care"), rs.getString("size_fit"),
                        rs.getString("colour_label"), strings(rs, "colour_families"), strings(rs, "pattern_tags"),
                        rs.getObject("category_id", UUID.class), rs.getLong("mrp_paise"), rs.getLong("sale_price_paise"),
                        rs.getInt("weight_grams"), rs.getString("hsn_code"), rs.getBoolean("featured"),
                        (Integer) rs.getObject("featured_rank"), rs.getString("status"), instant(rs, "first_published_at"),
                        rs.getTimestamp("updated_at").toInstant()))
                .optional().orElseThrow(() -> new NotFoundException(NOT_FOUND));
        List<UUID> collections = jdbc.sql("""
                        select pc.collection_id from product_collections pc join collections c on c.id = pc.collection_id
                        where pc.product_id = :id order by c.sort_order, c.slug""")
                .param("id", id).query(UUID.class).list();
        List<VariantView> variants = jdbc.sql(VARIANTS + " where v.product_id = :id order by array_position(array['XS','S','M','L'], v.size)")
                .param("id", id).param("now", Timestamp.from(clock.instant()))
                .query((rs, i) -> new VariantView(rs.getObject("id", UUID.class), rs.getString("size"), rs.getString("sku"),
                        rs.getInt("stock"), rs.getInt("held")))
                .list();
        List<ImageView> images = jdbc.sql("select id, url, alt, sort_order, kind, poster_url from product_images where product_id = :id order by sort_order, id")
                .param("id", id)
                .query((rs, i) -> new ImageView(rs.getObject("id", UUID.class), rs.getString("url"), rs.getString("alt"), rs.getInt("sort_order"),
                        rs.getString("kind"), rs.getString("poster_url")))
                .list();
        return new AdminProductView(r.id(), r.name(), r.slug(), r.nickname(), r.description(), r.care(), r.fit(), r.colour(),
                r.families(), r.tags(), r.category(), collections, r.mrp(), r.sale(), r.weight(), r.hsn(), r.featured(), r.rank(),
                r.status(), r.firstPublishedAt(), r.updatedAt(), variants, images);
    }

    private static final String VARIANTS = """
            select v.id, v.size, v.sku, v.stock,
                   coalesce((select sum(r.qty) from stock_reservations r where r.variant_id = v.id and r.released_at is null
                             and r.consumed_at is null and r.expires_at > :now), 0) as held
            from product_variants v""";

    private VariantView variant(UUID id) {
        return jdbc.sql(VARIANTS + " where v.id = :id").param("id", id).param("now", Timestamp.from(clock.instant()))
                .query((rs, i) -> new VariantView(rs.getObject("id", UUID.class), rs.getString("size"), rs.getString("sku"),
                        rs.getInt("stock"), rs.getInt("held")))
                .single();
    }

    private static List<String> strings(ResultSet rs, String column) throws SQLException {
        java.sql.Array array = rs.getArray(column);
        return array == null ? List.of() : List.of((String[]) array.getArray());
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }

    /** Field map for the audit trail: every form field, none of the derived ones. */
    private static Map<String, Object> snapshot(AdminProductView v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", v.name());
        m.put("slug", v.slug());
        m.put("nickname", v.nickname());
        m.put("description", v.description());
        m.put("fabricCare", v.fabricCare());
        m.put("sizeFit", v.sizeFit());
        m.put("colourLabel", v.colourLabel());
        m.put("colourFamilies", v.colourFamilies());
        m.put("patternTags", v.patternTags());
        m.put("categoryId", v.categoryId());
        m.put("collectionIds", v.collectionIds());
        m.put("mrpPaise", v.mrpPaise());
        m.put("salePricePaise", v.salePricePaise());
        m.put("weightGrams", v.weightGrams());
        m.put("hsnCode", v.hsnCode());
        m.put("featured", v.featured());
        m.put("featuredRank", v.featuredRank());
        m.put("status", v.status());
        return m;
    }

    private static Map<String, Object> statusSnapshot(AdminProductView v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", v.status());
        m.put("firstPublishedAt", v.firstPublishedAt());
        return m;
    }

    private Clean validate(ProductForm f, boolean creating) {
        FormErrors.Collector errors = new FormErrors.Collector();
        String name = Fields.line(errors, "name", f.name(), 2, 80);
        String nickname = Fields.line(errors, "nickname", f.nickname(), 0, 40);
        String description = Fields.text(errors, "description", f.description(), 4000);
        String care = Fields.text(errors, "fabricCare", f.fabricCare(), 2000);
        String fit = Fields.text(errors, "sizeFit", f.sizeFit(), 2000);
        String colour = Fields.line(errors, "colourLabel", f.colourLabel(), 0, 40);

        String slug = null;
        if (f.slug() != null && !f.slug().isBlank()) {
            try {
                slug = Slugs.from(f.slug());
            } catch (BadRequestException e) {
                errors.add("slug", "the link needs some letters or numbers");
            }
        } else if (creating && !name.isEmpty()) {
            try {
                slug = Slugs.from(name);
            } catch (BadRequestException e) {
                errors.add("name", e.getMessage());
            }
        }

        List<String> families = tags(errors, "colourFamilies", f.colourFamilies());
        List<String> patterns = tags(errors, "patternTags", f.patternTags());

        if (f.categoryId() == null || jdbc.sql("select count(*) from categories where id = :id").param("id", f.categoryId()).query(Long.class).single() == 0) {
            errors.add("categoryId", "choose a category");
        }
        List<UUID> collections = f.collectionIds() == null ? List.of() : new ArrayList<>(new LinkedHashSet<>(f.collectionIds()));
        if (collections.contains(null)
                || (!collections.isEmpty() && jdbc.sql("select count(*) from collections where id in (:ids)").param("ids", collections).query(Long.class).single() != collections.size())) {
            errors.add("collectionIds", "one of these collections no longer exists");
            collections = List.of();
        }

        if (f.mrpPaise() < 100 || f.mrpPaise() > 10_000_000) {
            errors.add("mrpPaise", "the MRP must be between ₹1 and ₹1,00,000");
        }
        if (f.salePricePaise() <= 0 || f.salePricePaise() > f.mrpPaise()) {
            errors.add("salePricePaise", "the sale price must be more than ₹0 and no more than the MRP");
        }
        if (f.weightGrams() < 50 || f.weightGrams() > 5000) {
            errors.add("weightGrams", "weight must be between 50 and 5000 grams");
        }
        String hsn = f.hsnCode() == null || f.hsnCode().isBlank() ? null : f.hsnCode().trim();
        if (hsn != null && !HSN.matcher(hsn).matches()) {
            errors.add("hsnCode", "the HSN code is 4 to 8 digits");
        }
        Integer rank = f.featured() ? f.featuredRank() : null;
        if (f.featuredRank() != null && (f.featuredRank() < 1 || f.featuredRank() > 99)) {
            errors.add("featuredRank", "the featured position is 1 to 99");
        }
        errors.throwIfAny();
        return new Clean(name, slug, nickname.isEmpty() ? null : nickname, description, care, fit, colour, families, patterns,
                f.categoryId(), collections, f.mrpPaise(), f.salePricePaise(), f.weightGrams(), hsn, f.featured(), rank);
    }

    private static List<String> tags(FormErrors.Collector errors, String field, List<String> raw) {
        List<String> out = new ArrayList<>(new LinkedHashSet<>(raw == null ? List.<String>of() : raw));
        if (out.size() > 5) {
            errors.add(field, "add at most 5");
        }
        for (String t : out) {
            if (t == null || !TAG.matcher(t).matches()) {
                errors.add(field, "use 2–20 lowercase letters or dashes");
            }
        }
        return out;
    }
}
