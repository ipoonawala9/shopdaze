package com.daze.inventory;

import com.daze.catalog.CatalogService;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Stock holds and decrements. Every write locks the affected variant rows in id order
 * (so concurrent checkouts can't deadlock) and must join the caller's transaction.
 */
@Service
public class InventoryService {

    private final JdbcClient jdbc;
    private final CatalogService catalog;
    private final Clock clock;

    public InventoryService(JdbcClient jdbc, CatalogService catalog, Clock clock) {
        this.jdbc = jdbc;
        this.catalog = catalog;
        this.clock = clock;
    }

    public Map<UUID, Integer> available(Collection<UUID> variantIds) {
        if (variantIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Integer> out = new HashMap<>();
        jdbc.sql("select v.id, " + Availability.of("v") + " as available from product_variants v where v.id in (:ids)")
                .param("ids", List.copyOf(variantIds)).param("now", now())
                .query((rs, i) -> out.put(rs.getObject("id", UUID.class), rs.getInt("available")))
                .list();
        return out;
    }

    /** Holds stock for an order until {@code expiresAt}, or throws listing every line that can't be covered. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void reserve(UUID orderId, Map<UUID, Integer> qtyByVariant, Instant expiresAt) {
        Map<UUID, Integer> sorted = new TreeMap<>(qtyByVariant);
        record Row(UUID id, String slug, String size, int available) {}
        Map<UUID, Row> rows = new HashMap<>();
        lock(sorted.keySet());
        jdbc.sql("select v.id, p.slug, v.size, " + Availability.of("v") + " as available "
                        + "from product_variants v join products p on p.id = v.product_id where v.id in (:ids)")
                .param("ids", List.copyOf(sorted.keySet())).param("now", now())
                .query((rs, i) -> rows.put(rs.getObject("id", UUID.class),
                        new Row(rs.getObject("id", UUID.class), rs.getString("slug"), rs.getString("size"), rs.getInt("available"))))
                .list();

        List<StockShortfall> shortfalls = new ArrayList<>();
        sorted.forEach((variantId, qty) -> {
            Row row = rows.get(variantId);
            int available = row == null ? 0 : Math.max(0, row.available());
            if (qty > available) {
                shortfalls.add(new StockShortfall(row == null ? "unknown" : row.slug(), row == null ? "?" : row.size(), qty, available));
            }
        });
        if (!shortfalls.isEmpty()) {
            throw new OutOfStockException(shortfalls);
        }
        sorted.forEach((variantId, qty) -> jdbc.sql(
                        "insert into stock_reservations (order_id, variant_id, qty, expires_at) values (:order, :variant, :qty, :exp)")
                .param("order", orderId).param("variant", variantId).param("qty", qty).param("exp", Timestamp.from(expiresAt))
                .update());
        evictCatalogAfterCommit();
    }

    /**
     * Turns a paid order's items into real stock decrements. Counts other orders' open holds but not
     * this order's own (expired or not). Returns false, changing nothing, if any line no longer fits.
     * Callers guarantee it runs once per order (PaymentService holds the order-row lock).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean claimForPaidOrder(UUID orderId) {
        Map<UUID, Integer> needed = new TreeMap<>();
        jdbc.sql("select variant_id, sum(qty) as qty from order_items where order_id = :order group by variant_id")
                .param("order", orderId)
                .query((rs, i) -> needed.put(rs.getObject("variant_id", UUID.class), rs.getInt("qty")))
                .list();
        if (needed.isEmpty()) {
            return false;
        }
        lock(needed.keySet());
        Map<UUID, Integer> free = new HashMap<>();
        jdbc.sql("""
                        select v.id, v.stock - coalesce((select sum(r.qty) from stock_reservations r
                            where r.variant_id = v.id and r.order_id <> :order and r.released_at is null
                              and r.consumed_at is null and r.expires_at > :now), 0) as free
                        from product_variants v where v.id in (:ids)""")
                .param("order", orderId).param("now", now()).param("ids", List.copyOf(needed.keySet()))
                .query((rs, i) -> free.put(rs.getObject("id", UUID.class), rs.getInt("free")))
                .list();
        boolean fits = needed.entrySet().stream().allMatch(e -> free.getOrDefault(e.getKey(), 0) >= e.getValue());
        if (!fits) {
            return false;
        }
        needed.forEach((variantId, qty) -> jdbc.sql("update product_variants set stock = stock - :qty where id = :id and stock >= :qty")
                .param("qty", qty).param("id", variantId).update());
        jdbc.sql("update stock_reservations set consumed_at = :now where order_id = :order and released_at is null and consumed_at is null")
                .param("now", now()).param("order", orderId).update();
        evictCatalogAfterCommit();
        return true;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void release(UUID orderId) {
        int changed = jdbc.sql("update stock_reservations set released_at = :now where order_id = :order and released_at is null and consumed_at is null")
                .param("now", now()).param("order", orderId).update();
        if (changed > 0) {
            evictCatalogAfterCommit();
        }
    }

    /**
     * Takes stock straight away (an approved exchange's new size). Counts every open, unexpired hold.
     * Throws {@link OutOfStockException} and changes nothing if it doesn't fit.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void take(UUID variantId, int qty) {
        lock(List.of(variantId));
        record Row(String slug, String size, int free) {}
        Row row = jdbc.sql("""
                        select p.slug, v.size, v.stock - coalesce((select sum(r.qty) from stock_reservations r
                            where r.variant_id = v.id and r.released_at is null and r.consumed_at is null and r.expires_at > :now), 0) as free
                        from product_variants v join products p on p.id = v.product_id where v.id = :id""")
                .param("now", now()).param("id", variantId)
                .query((rs, i) -> new Row(rs.getString("slug"), rs.getString("size"), rs.getInt("free")))
                .single();
        if (row.free() < qty) {
            throw new OutOfStockException(List.of(new StockShortfall(row.slug(), row.size(), qty, Math.max(0, row.free()))));
        }
        jdbc.sql("update product_variants set stock = stock - :qty where id = :id").param("qty", qty).param("id", variantId).update();
        evictCatalogAfterCommit();
    }

    /** Puts stock back (a received exchange return, or a cancelled approval). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void restock(UUID variantId, int qty) {
        lock(List.of(variantId));
        jdbc.sql("update product_variants set stock = stock + :qty where id = :id").param("qty", qty).param("id", variantId).update();
        evictCatalogAfterCommit();
    }

    /**
     * NO KEY UPDATE, not UPDATE: checkout inserts order_items (FK to the variant, which takes KEY SHARE)
     * before reserving, and a plain FOR UPDATE would wait on another checkout's KEY SHARE while that
     * checkout waits on ours: a deadlock. NO KEY UPDATE still serialises stock writers on the row.
     */
    private void lock(Collection<UUID> variantIds) {
        jdbc.sql("select id from product_variants where id in (:ids) order by id for no key update")
                .param("ids", List.copyOf(variantIds)).query(UUID.class).list();
    }

    private Timestamp now() {
        return Timestamp.from(clock.instant());
    }

    private void evictCatalogAfterCommit() {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                catalog.evictAll();
            }
        });
    }
}
