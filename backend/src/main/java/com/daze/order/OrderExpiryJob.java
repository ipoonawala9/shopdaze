package com.daze.order;

import com.daze.inventory.InventoryService;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Expires unpaid orders after their 15-minute hold and gives the stock back. Skips the database
 * entirely when nothing is pending, so an idle shop lets the free-tier database sleep.
 */
@Component
public class OrderExpiryJob {

    public enum Result { RAN, SKIPPED }

    private static final Logger log = LoggerFactory.getLogger(OrderExpiryJob.class);

    private final JdbcClient jdbc;
    private final InventoryService inventory;
    private final OrderExpiryFlag flag;
    private final TransactionTemplate tx;
    private final Clock clock;

    public OrderExpiryJob(JdbcClient jdbc, InventoryService inventory, OrderExpiryFlag flag, TransactionTemplate tx, Clock clock) {
        this.jdbc = jdbc;
        this.inventory = inventory;
        this.flag = flag;
        this.tx = tx;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    public Result run() {
        if (!flag.isPending()) {
            return Result.SKIPPED;
        }
        Timestamp now = Timestamp.from(clock.instant());
        List<UUID> expired = tx.execute(status -> {
            List<UUID> ids = jdbc.sql("""
                            update orders set status = 'EXPIRED', updated_at = :now
                            where status = 'PENDING_PAYMENT' and expires_at < :now returning id""")
                    .param("now", now).query(UUID.class).list();
            ids.forEach(inventory::release);
            return ids;
        });
        if (expired != null && !expired.isEmpty()) {
            log.info("expired {} unpaid order(s)", expired.size());
        }
        boolean stillPending = jdbc.sql("select exists (select 1 from orders where status = 'PENDING_PAYMENT')")
                .query(Boolean.class).single();
        if (!stillPending) {
            flag.clear();
        }
        return Result.RAN;
    }
}
