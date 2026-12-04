package com.daze.admin.overview;

import com.daze.admin.overview.dto.Overview;
import com.daze.admin.overview.dto.Overview.Funnel;
import com.daze.admin.overview.dto.Overview.LowStock;
import com.daze.admin.overview.dto.Overview.Revenue;
import com.daze.admin.overview.dto.Overview.TopProduct;
import com.daze.admin.overview.dto.Overview.Window;
import com.daze.inventory.Availability;
import com.daze.order.OrderStatus;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public class OverviewQuery {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    static final int LOW_STOCK_AT = 2;

    private final JdbcClient jdbc;
    private final Clock clock;

    public OverviewQuery(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public Overview overview() {
        Instant now = clock.instant();
        LocalDate today = now.atZone(IST).toLocalDate();
        Instant start30 = today.minusDays(29).atStartOfDay(IST).toInstant();
        Revenue revenue = new Revenue(window(today.atStartOfDay(IST).toInstant()), window(today.minusDays(6).atStartOfDay(IST).toInstant()),
                window(start30));

        Map<String, Integer> byStatus = new LinkedHashMap<>();
        for (OrderStatus s : OrderStatus.values()) {
            byStatus.put(s.name(), 0);
        }
        jdbc.sql("select status, count(*) as n from orders group by status")
                .query((rs, i) -> byStatus.put(rs.getString("status"), rs.getInt("n"))).list();

        int toPack = count("""
                select count(*) from orders o where o.status = 'PAID'
                  and not exists (select 1 from shipments s where s.order_id = o.id and s.status not in ('FAILED', 'CANCELLED'))""");
        int needsAttention = count("select count(*) from orders where status = 'NEEDS_ATTENTION'");
        int exchangesWaiting = count("select count(*) from exchange_requests where status = 'REQUESTED'");
        int pendingRefunds = count("select count(distinct order_id) from refunds where status = 'PENDING'"); // orders, as listed by ?refund=PENDING

        List<LowStock> lowStock = jdbc.sql("""
                        select p.name, p.slug, v.size, %s as free
                        from product_variants v join products p on p.id = v.product_id
                        where p.status = 'ACTIVE' and %s <= :max
                        order by free, p.name, v.size limit 20""".formatted(Availability.of("v"), Availability.of("v")))
                .param("now", Timestamp.from(now)).param("max", LOW_STOCK_AT)
                .query((rs, i) -> new LowStock(rs.getString("name"), rs.getString("slug"), rs.getString("size"), rs.getInt("free"))).list();

        // revenue comes from the prices stored on the order lines, never today's prices
        List<TopProduct> top = jdbc.sql("""
                        select max(i.product_name) as name, i.slug, sum(i.qty) as qty, sum(i.line_total_paise) as revenue
                        from order_items i join orders o on o.id = i.order_id
                        where o.kind = 'SALE' and o.paid_at >= :from
                        group by i.slug order by qty desc, revenue desc, i.slug limit 5""")
                .param("from", Timestamp.from(start30))
                .query((rs, i) -> new TopProduct(rs.getString("name"), rs.getString("slug"), rs.getInt("qty"), rs.getLong("revenue"))).list();

        Timestamp from30 = Timestamp.from(start30);
        Funnel funnel = new Funnel(actors("VIEW", from30), actors("ADD_TO_CART", from30),
                jdbc.sql("select count(distinct user_id) from orders where kind = 'SALE' and paid_at >= :from")
                        .param("from", from30).query(Integer.class).single());

        return new Overview(revenue, byStatus, toPack, needsAttention, exchangesWaiting, pendingRefunds, lowStock, top, funnel);
    }

    /** Distinct shoppers (an account, or else a browser) with this kind of event since {@code from}. */
    private int actors(String type, Timestamp from) {
        return jdbc.sql("select count(distinct coalesce('u:' || user_id, 'a:' || anon_id)) from events where type = :type and created_at >= :from")
                .param("type", type).param("from", from).query(Integer.class).single();
    }

    private Window window(Instant from) {
        Timestamp f = Timestamp.from(from);
        var gross = jdbc.sql("select coalesce(sum(total_paise), 0) as gross, count(*) as n from orders where kind = 'SALE' and paid_at >= :from")
                .param("from", f).query((rs, i) -> new long[] {rs.getLong("gross"), rs.getLong("n")}).single();
        long refunded = jdbc.sql("select coalesce(sum(amount_paise), 0) from refunds where status = 'SUCCEEDED' and created_at >= :from")
                .param("from", f).query(Long.class).single();
        return new Window(gross[0], refunded, (int) gross[1]);
    }

    private int count(String sql) {
        return jdbc.sql(sql).query(Integer.class).single();
    }
}
