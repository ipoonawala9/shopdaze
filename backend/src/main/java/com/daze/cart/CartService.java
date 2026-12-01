package com.daze.cart;

import com.daze.cart.dto.CartLineInput;
import com.daze.cart.dto.CartLineView;
import com.daze.cart.dto.CartView;
import com.daze.common.TooManyRequestsException;
import com.daze.inventory.Availability;
import com.daze.security.RateLimitPolicy;
import com.daze.security.RateLimiter;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The signed-in shopper's bag on the server. The browser's bag is the working copy and is pushed
 * here whole (replace, never merge), so repeated syncs are idempotent. Prices always come from the
 * catalogue, never from the request.
 */
@Service
public class CartService {

    public static final int MAX_PER_LINE = 5;
    private static final Set<String> SIZES = Set.of("XS", "S", "M", "L");
    private static final RateLimitPolicy REPLACE = new RateLimitPolicy("cart-replace", 60, Duration.ofHours(1));

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final RateLimiter limiter;
    private final Clock clock;

    public CartService(JdbcClient jdbc, TransactionTemplate tx, RateLimiter limiter, Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.limiter = limiter;
        this.clock = clock;
    }

    public CartView get(UUID userId) {
        List<CartLineView> lines = jdbc.sql("""
                        select p.slug, p.name, v.size, pp.price_paise, p.mrp_paise, p.status, ci.qty,
                               (select i.url from product_images i where i.product_id = p.id and i.kind = 'IMAGE' order by i.sort_order limit 1) as image,
                               """ + Availability.forShopper("v") + """
                         as available
                        from carts c join cart_items ci on ci.cart_id = c.id
                        join product_variants v on v.id = ci.variant_id join products p on p.id = v.product_id
                        join product_prices pp on pp.product_id = p.id
                        where c.user_id = :user order by ci.position""")
                .param("user", userId).param("now", Timestamp.from(clock.instant()))
                .query((rs, i) -> {
                    int qty = rs.getInt("qty");
                    int available = Math.max(0, rs.getInt("available"));
                    String problem = !"ACTIVE".equals(rs.getString("status")) ? "UNAVAILABLE"
                            : available == 0 ? "SOLD_OUT"
                            : qty > available ? "ONLY_N_LEFT" : null;
                    return new CartLineView(rs.getString("slug"), rs.getString("name"), rs.getString("size"), rs.getString("image"),
                            rs.getLong("price_paise"), rs.getLong("mrp_paise"), qty, available, problem);
                })
                .list();
        long subtotal = lines.stream().mapToLong(l -> l.unitPrice() * l.qty()).sum();
        int count = lines.stream().mapToInt(CartLineView::qty).sum();
        boolean ready = !lines.isEmpty() && lines.stream().allMatch(l -> l.problem() == null);
        return new CartView(lines, subtotal, count, ready);
    }

    /** Makes the server bag exactly this list: unknown lines dropped, duplicates summed, quantities capped. */
    public CartView replace(UUID userId, List<CartLineInput> items) {
        if (!limiter.tryConsume(userId.toString(), REPLACE)) {
            throw new TooManyRequestsException();
        }
        Map<String, Integer> wanted = new LinkedHashMap<>();
        for (CartLineInput in : items) {
            if (in.slug() != null && in.slug().matches("^[a-z0-9-]{1,60}$") && SIZES.contains(in.size())) {
                wanted.merge(in.slug() + "|" + in.size(), Math.min(in.qty(), MAX_PER_LINE), (a, b) -> Math.min(MAX_PER_LINE, a + b));
            }
        }
        Map<String, UUID> variants = resolve(wanted.keySet());
        tx.executeWithoutResult(status -> {
            UUID cartId = jdbc.sql("""
                            insert into carts (user_id) values (:user)
                            on conflict (user_id) do update set updated_at = now() returning id""")
                    .param("user", userId).query(UUID.class).single();
            jdbc.sql("delete from cart_items where cart_id = :cart").param("cart", cartId).update();
            int position = 0;
            for (Map.Entry<String, Integer> e : wanted.entrySet()) {
                UUID variantId = variants.get(e.getKey());
                if (variantId == null) {
                    continue;
                }
                jdbc.sql("insert into cart_items (cart_id, variant_id, qty, position) values (:cart, :variant, :qty, :pos)")
                        .param("cart", cartId).param("variant", variantId)
                        .param("qty", Math.min(MAX_PER_LINE, e.getValue())).param("pos", position++).update();
            }
        });
        return get(userId);
    }

    public void clear(UUID userId) {
        jdbc.sql("delete from cart_items where cart_id in (select id from carts where user_id = :user)").param("user", userId).update();
    }

    private Map<String, UUID> resolve(Set<String> keys) {
        if (keys.isEmpty()) {
            return Map.of();
        }
        List<String> slugs = new ArrayList<>();
        keys.forEach(k -> slugs.add(k.substring(0, k.indexOf('|'))));
        Map<String, UUID> out = new HashMap<>();
        jdbc.sql("select p.slug, v.size, v.id from product_variants v join products p on p.id = v.product_id where p.slug in (:slugs) and p.status <> 'DRAFT'")
                .param("slugs", slugs)
                .query((rs, i) -> out.put(rs.getString("slug") + "|" + rs.getString("size"), rs.getObject("id", UUID.class)))
                .list();
        return out;
    }
}
