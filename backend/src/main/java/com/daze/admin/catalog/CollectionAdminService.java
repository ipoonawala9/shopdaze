package com.daze.admin.catalog;

import com.daze.admin.catalog.dto.AdminCollectionView;
import com.daze.admin.catalog.dto.CollectionForm;
import com.daze.audit.AuditService;
import com.daze.catalog.CatalogService;
import com.daze.common.BadRequestException;
import com.daze.common.ConflictException;
import com.daze.common.NotFoundException;
import com.daze.media.CloudinaryProperties;
import com.daze.media.ImageUrls;
import com.daze.storefront.StorefrontRevalidator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Admin writes to collections. Same pattern as products: write and audit together, cache and storefront after. */
@Service
public class CollectionAdminService {

    static final String SLUG_TAKEN = "another collection already uses this link";
    static final String STALE = "this collection changed since you opened it — reload to see the latest";
    static final String HAS_PRODUCTS = "move this collection's products out first";
    private static final String NOT_FOUND = "collection not found";

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final AuditService audit;
    private final CatalogService catalog;
    private final StorefrontRevalidator revalidator;
    private final String cloudName;

    CollectionAdminService(JdbcClient jdbc, TransactionTemplate tx, AuditService audit, CatalogService catalog,
            StorefrontRevalidator revalidator, CloudinaryProperties cloudinary) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.audit = audit;
        this.catalog = catalog;
        this.revalidator = revalidator;
        this.cloudName = cloudinary.cloudName();
    }

    static final java.util.Set<String> STATES = java.util.Set.of("LIVE", "COMING_SOON", "HIDDEN");

    private record Clean(String name, String slug, String description, String bannerUrl, int sortOrder, boolean isNew,
            Integer discountPercent, String state, String teaser) {}

    public List<AdminCollectionView> list() {
        return jdbc.sql(SELECT + " order by c.sort_order, c.slug").query(MAPPER).list();
    }

    public AdminCollectionView create(UUID actor, CollectionForm form) {
        Clean c = validate(form, true);
        AdminCollectionView view;
        try {
            view = tx.execute(status -> {
                if (slugTaken(c.slug(), null)) {
                    throw new ConflictException(SLUG_TAKEN);
                }
                UUID id = jdbc.sql("""
                                insert into collections (slug, name, description, banner_url, sort_order, is_new,
                                  discount_percent, state, teaser)
                                values (:slug, :name, :description, :banner, :sort, :isNew, :discount, :state, :teaser)
                                returning id""")
                        .param("slug", c.slug()).param("name", c.name()).param("description", c.description())
                        .param("banner", c.bannerUrl()).param("sort", c.sortOrder()).param("isNew", c.isNew())
                        .param("discount", c.discountPercent(), java.sql.Types.INTEGER).param("state", c.state())
                        .param("teaser", c.teaser()).query(UUID.class).single();
                AdminCollectionView created = load(id);
                audit.record(actor, AuditService.Actions.COLLECTION_SAVED, "collection", id.toString(), null, snapshot(created));
                return created;
            });
        } catch (DuplicateKeyException e) {
            throw new ConflictException(SLUG_TAKEN);
        }
        published();
        return view;
    }

    public AdminCollectionView update(UUID actor, UUID id, CollectionForm form) {
        Clean c = validate(form, false);
        AdminCollectionView view;
        try {
            view = tx.execute(status -> {
                AdminCollectionView before = lockAndLoad(id);
                if (!before.updatedAt().equals(form.expectedUpdatedAt())) {
                    throw new ConflictException(STALE);
                }
                String slug = c.slug() == null ? before.slug() : c.slug();
                if (slugTaken(slug, id)) {
                    throw new ConflictException(SLUG_TAKEN);
                }
                jdbc.sql("""
                                update collections set slug = :slug, name = :name, description = :description, banner_url = :banner,
                                  sort_order = :sort, is_new = :isNew, discount_percent = :discount, state = :state, teaser = :teaser,
                                  updated_at = greatest(now(), updated_at + interval '1 microsecond')
                                where id = :id""")
                        .param("slug", slug).param("name", c.name()).param("description", c.description())
                        .param("banner", c.bannerUrl()).param("sort", c.sortOrder()).param("isNew", c.isNew())
                        .param("discount", c.discountPercent(), java.sql.Types.INTEGER).param("state", c.state())
                        .param("teaser", c.teaser()).param("id", id).update();
                AdminCollectionView after = load(id);
                audit.record(actor, AuditService.Actions.COLLECTION_SAVED, "collection", id.toString(), snapshot(before), snapshot(after));
                return after;
            });
        } catch (DuplicateKeyException e) {
            throw new ConflictException(SLUG_TAKEN);
        }
        published();
        return view;
    }

    public void delete(UUID actor, UUID id) {
        tx.executeWithoutResult(status -> {
            AdminCollectionView before = lockAndLoad(id);
            if (before.productCount() > 0) {
                throw new ConflictException(HAS_PRODUCTS);
            }
            jdbc.sql("delete from collections where id = :id").param("id", id).update();
            audit.record(actor, AuditService.Actions.COLLECTION_DELETED, "collection", id.toString(), snapshot(before), null);
        });
        published();
    }

    private void published() {
        catalog.evictAll();
        revalidator.revalidate("catalog");
    }

    private static final String SELECT = """
            select c.id, c.slug, c.name, c.description, c.banner_url, c.sort_order, c.is_new, c.discount_percent, c.state, c.teaser,
                   c.updated_at, (select count(*) from product_collections pc where pc.collection_id = c.id) as product_count
            from collections c""";

    private static final org.springframework.jdbc.core.RowMapper<AdminCollectionView> MAPPER = (rs, i) -> new AdminCollectionView(
            rs.getObject("id", UUID.class), rs.getString("slug"), rs.getString("name"), rs.getString("description"),
            rs.getString("banner_url"), rs.getInt("sort_order"), rs.getLong("product_count"), rs.getBoolean("is_new"),
            rs.getObject("discount_percent", Integer.class), rs.getString("state"), rs.getString("teaser"),
            rs.getTimestamp("updated_at").toInstant());

    private AdminCollectionView load(UUID id) {
        return jdbc.sql(SELECT + " where c.id = :id").param("id", id).query(MAPPER).optional()
                .orElseThrow(() -> new NotFoundException(NOT_FOUND));
    }

    /** Locks the row so a product can't be added between the check and the delete. */
    private AdminCollectionView lockAndLoad(UUID id) {
        jdbc.sql("select id from collections where id = :id for update").param("id", id).query(UUID.class).optional()
                .orElseThrow(() -> new NotFoundException(NOT_FOUND));
        return load(id);
    }

    private boolean slugTaken(String slug, UUID except) {
        return jdbc.sql("select count(*) from collections where slug = :slug and (cast(:except as uuid) is null or id <> :except)")
                .param("slug", slug).param("except", except).query(Long.class).single() > 0;
    }

    private static Map<String, Object> snapshot(AdminCollectionView v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", v.name());
        m.put("slug", v.slug());
        m.put("description", v.description());
        m.put("bannerUrl", v.bannerUrl());
        m.put("sortOrder", v.sortOrder());
        m.put("isNew", v.isNew());
        m.put("discountPercent", v.discountPercent());
        m.put("state", v.state());
        m.put("teaser", v.teaser());
        return m;
    }

    private Clean validate(CollectionForm f, boolean creating) {
        FormErrors.Collector errors = new FormErrors.Collector();
        String name = Fields.line(errors, "name", f.name(), 2, 80);
        String description = Fields.text(errors, "description", f.description(), 2000);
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
        String banner = f.bannerUrl() == null || f.bannerUrl().isBlank() ? null : f.bannerUrl().trim();
        if (banner != null && !ImageUrls.allowed(banner, cloudName)) {
            errors.add("bannerUrl", "use an image uploaded here, or a path on this site");
        }
        if (f.sortOrder() < 0 || f.sortOrder() > 999) {
            errors.add("sortOrder", "the order is 0 to 999");
        }
        if (f.discountPercent() != null && (f.discountPercent() < 1 || f.discountPercent() > 90)) {
            errors.add("discountPercent", "the discount is 1% to 90%, or blank for none");
        }
        String state = f.state() == null || f.state().isBlank() ? "LIVE" : f.state().strip();
        if (!STATES.contains(state)) {
            errors.add("state", "the state is live, coming soon or hidden");
        }
        String teaser = Fields.line(errors, "teaser", f.teaser(), 0, 120);
        if (!creating && f.expectedUpdatedAt() == null) {
            errors.add("expectedUpdatedAt", "reload the page and try again");
        }
        errors.throwIfAny();
        return new Clean(name, slug, description.isEmpty() ? null : description, banner, f.sortOrder(), f.isNew(),
                f.discountPercent(), state, teaser.isEmpty() ? null : teaser);
    }
}
