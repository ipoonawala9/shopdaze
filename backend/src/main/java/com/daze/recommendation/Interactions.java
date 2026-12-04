package com.daze.recommendation;

import java.sql.Array;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Reads what shoppers did, for training. An actor is a signed-in user ({@code u:<id>}) or, without one, a browser
 * ({@code a:<id>}). Purchases come from paid sale orders (refunded ones still count as a signal); only ACTIVE products.
 */
@Component
public class Interactions {

    static final double VIEW = 1, ADD_TO_CART = 3, PURCHASE = 5;

    /** One actor's summed interest in one product, and when they last showed it. */
    public record Triple(String actor, UUID productId, double weight, Instant lastAt) {}

    private final JdbcClient jdbc;

    Interactions(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * One basket per paid sale order and per signed-in shopper-day (Indian date) of bag adds; baskets of two or more
     * pieces. Anonymous bag adds don't count: anyone can mint browser ids, so they could steer the pairs.
     */
    public List<Set<UUID>> baskets(Instant since) {
        return jdbc.sql("""
                        with lines as (
                            select o.id::text as basket, oi.product_id
                            from orders o join order_items oi on oi.order_id = o.id
                            where o.kind = 'SALE' and o.status in ('PAID', 'REFUNDED') and o.paid_at >= :since
                            union all
                            select 'u:' || e.user_id || '@'
                                       || ((e.created_at at time zone 'Asia/Kolkata')::date)::text,
                                   e.product_id
                            from events e
                            where e.type = 'ADD_TO_CART' and e.user_id is not null and e.created_at >= :since
                        )
                        select array_agg(distinct l.product_id) as products
                        from lines l join products p on p.id = l.product_id and p.status = 'ACTIVE'
                        group by l.basket
                        having count(distinct l.product_id) >= 2""")
                .param("since", Timestamp.from(since))
                .query((rs, i) -> Set.copyOf(uuids(rs.getArray("products"))))
                .list();
    }

    /** Summed interactions per actor and product, the {@code maxActors} most recently active actors first. */
    public List<Triple> triples(int maxActors, int maxRows) {
        return jdbc.sql("""
                        with raw as (
                            select coalesce('u:' || e.user_id, 'a:' || e.anon_id) as actor, e.product_id,
                                   case e.type when 'VIEW' then :view else :cart end as w, e.created_at as at
                            from events e
                            union all
                            select 'u:' || o.user_id, oi.product_id, :purchase, o.paid_at
                            from orders o join order_items oi on oi.order_id = o.id
                            where o.kind = 'SALE' and o.status in ('PAID', 'REFUNDED')
                        ),
                        agg as (
                            select r.actor, r.product_id, sum(r.w)::float8 as weight, max(r.at) as last_at
                            from raw r join products p on p.id = r.product_id and p.status = 'ACTIVE'
                            group by r.actor, r.product_id
                        ),
                        actors as (
                            select actor, max(last_at) as recent from agg group by actor
                            order by recent desc, actor limit :maxActors
                        )
                        select a.actor, a.product_id, a.weight, a.last_at
                        from agg a join actors x on x.actor = a.actor
                        order by x.recent desc, a.actor, a.last_at desc
                        limit :maxRows""")
                .param("view", VIEW).param("cart", ADD_TO_CART).param("purchase", PURCHASE)
                .param("maxActors", maxActors).param("maxRows", maxRows)
                .query((rs, i) -> new Triple(rs.getString("actor"), rs.getObject("product_id", UUID.class),
                        rs.getDouble("weight"), rs.getTimestamp("last_at").toInstant()))
                .list();
    }

    private static List<UUID> uuids(Array array) throws SQLException {
        List<UUID> out = new ArrayList<>();
        for (Object o : (Object[]) array.getArray()) {
            out.add((UUID) o);
        }
        return out;
    }
}
