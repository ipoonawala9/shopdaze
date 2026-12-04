package com.daze.admin.catalog;

import com.daze.admin.catalog.dto.PairingView;
import com.daze.audit.AuditService;
import com.daze.catalog.CatalogService;
import com.daze.common.BadRequestException;
import com.daze.common.NotFoundException;
import com.daze.storefront.StorefrontRevalidator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** The pieces an admin pins in a product's "complete the look". They come first, before the computed ones. */
@Service
class PairingAdminService {

    static final int MAX = 4;

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final AuditService audit;
    private final CatalogService catalog;
    private final StorefrontRevalidator revalidator;

    PairingAdminService(JdbcClient jdbc, TransactionTemplate tx, AuditService audit, CatalogService catalog,
            StorefrontRevalidator revalidator) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.audit = audit;
        this.catalog = catalog;
        this.revalidator = revalidator;
    }

    List<PairingView> list(UUID productId) {
        requireProduct(productId, false);
        return load(productId);
    }

    List<PairingView> replace(UUID actor, UUID productId, List<UUID> ids) {
        if (ids == null) {
            throw new BadRequestException("choose up to " + MAX + " pieces");
        }
        if (ids.size() > MAX) {
            throw new BadRequestException("pin up to " + MAX + " pieces");
        }
        if (new HashSet<>(ids).size() != ids.size()) {
            throw new BadRequestException("each piece can be pinned once");
        }
        if (ids.contains(productId)) {
            throw new BadRequestException("a piece can't complete its own look");
        }
        List<PairingView> after = tx.execute(status -> {
            requireProduct(productId, true);
            long usable = ids.isEmpty() ? 0 : jdbc.sql("select count(*) from products where id = any(:ids) and status in ('ACTIVE', 'DRAFT')")
                    .param("ids", ids.toArray(UUID[]::new)).query(Long.class).single();
            if (usable != ids.size()) {
                throw new BadRequestException("only live or draft pieces can be pinned");
            }
            List<UUID> before = jdbc.sql("select paired_product_id from product_pairings where product_id = :id order by sort_order")
                    .param("id", productId).query(UUID.class).list();
            jdbc.sql("delete from product_pairings where product_id = :id").param("id", productId).update();
            for (int i = 0; i < ids.size(); i++) {
                jdbc.sql("insert into product_pairings (product_id, paired_product_id, sort_order) values (:p, :q, :o)")
                        .param("p", productId).param("q", ids.get(i)).param("o", i).update();
            }
            audit.record(actor, AuditService.Actions.PAIRINGS_UPDATED, "product", productId.toString(),
                    Map.of("productIds", before), Map.of("productIds", ids));
            return load(productId);
        });
        catalog.evictAll();
        revalidator.revalidate("catalog");
        return after;
    }

    private void requireProduct(UUID id, boolean lock) {
        boolean exists = !jdbc.sql("select id from products where id = :id" + (lock ? " for update" : ""))
                .param("id", id).query(UUID.class).list().isEmpty();
        if (!exists) {
            throw new NotFoundException("product not found");
        }
    }

    private List<PairingView> load(UUID productId) {
        return jdbc.sql("""
                        select p.id, p.slug, p.name, p.status,
                               (select i.url from product_images i where i.product_id = p.id and i.kind = 'IMAGE'
                                order by i.sort_order, i.id limit 1) as image_url
                        from product_pairings pp join products p on p.id = pp.paired_product_id
                        where pp.product_id = :id order by pp.sort_order""")
                .param("id", productId)
                .query((rs, i) -> new PairingView(rs.getObject("id", UUID.class), rs.getString("slug"), rs.getString("name"),
                        rs.getString("status"), rs.getString("image_url")))
                .list();
    }
}
