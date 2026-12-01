package com.daze.exchange;

import com.daze.common.BadRequestException;
import com.daze.common.ConflictException;
import com.daze.common.GoneException;
import com.daze.common.NotFoundException;
import com.daze.common.TextSanitizer;
import com.daze.common.TooManyRequestsException;
import com.daze.exchange.dto.ExchangeRequestBody;
import com.daze.media.MediaService;
import com.daze.media.UploadedImage;
import com.daze.security.RateLimitPolicy;
import com.daze.security.RateLimiter;
import com.daze.shipment.ShipmentTracker;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** A customer asking to swap a delivered item for another size, within 48 hours of delivery. */
@Service
public class ExchangeService {

    static final int MAX_PHOTOS = 3;
    static final Set<String> SIZES = Set.of("XS", "S", "M", "L");
    private static final RateLimitPolicy LIMIT = new RateLimitPolicy("exchange", 5, Duration.ofHours(1));

    private record Order(UUID id, String kind, String status, Instant deliveredAt) {}

    private record Item(UUID id, UUID productId, String name, String size, int qty) {}

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final RateLimiter limiter;
    private final ExchangeEmails emails;
    private final MediaService media;
    private final JsonMapper json;
    private final Clock clock;

    public ExchangeService(JdbcClient jdbc, TransactionTemplate tx, RateLimiter limiter, ExchangeEmails emails, MediaService media,
            JsonMapper json, Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.limiter = limiter;
        this.emails = emails;
        this.media = media;
        this.json = json;
        this.clock = clock;
    }

    public ExchangeView request(UUID userId, String number, ExchangeRequestBody body) {
        Order order = jdbc.sql("""
                        select o.id, o.kind, o.status,
                               (select s.delivered_at from shipments s where s.order_id = o.id and s.status = 'DELIVERED'
                                order by s.created_at desc limit 1) as delivered_at
                        from orders o where o.user_id = :user and o.number = :n""")
                .param("user", userId).param("n", number)
                .query((rs, i) -> {
                    Timestamp d = rs.getTimestamp("delivered_at");
                    return new Order(rs.getObject("id", UUID.class), rs.getString("kind"), rs.getString("status"), d == null ? null : d.toInstant());
                })
                .optional().orElseThrow(NotFoundException::new);
        // Counted per customer for every attempt on their own order, so the form can't be used to spam the shop's inbox.
        if (!limiter.tryConsume(userId.toString(), LIMIT)) {
            throw new TooManyRequestsException();
        }
        if (!"SALE".equals(order.kind()) || !"PAID".equals(order.status()) || order.deliveredAt() == null) {
            throw new ConflictException("exchanges open once your order is delivered");
        }
        Instant now = clock.instant();
        if (now.isAfter(order.deliveredAt().plus(ShipmentTracker.EXCHANGE_WINDOW))) {
            throw new GoneException("the 48-hour exchange window for this order has closed");
        }
        Item item = jdbc.sql("select id, product_id, product_name, size, qty from order_items where id = :id and order_id = :o")
                .param("id", body.itemId()).param("o", order.id())
                .query((rs, i) -> new Item(rs.getObject("id", UUID.class), rs.getObject("product_id", UUID.class), rs.getString("product_name"),
                        rs.getString("size"), rs.getInt("qty")))
                .optional().orElseThrow(NotFoundException::new);
        String size = body.size() == null ? "" : body.size().strip().toUpperCase(java.util.Locale.ROOT);
        boolean variantExists = SIZES.contains(size) && jdbc.sql("select exists (select 1 from product_variants where product_id = :p and size = :s)")
                .param("p", item.productId()).param("s", size).query(Boolean.class).single();
        if (!variantExists || size.equals(item.size())) {
            throw new BadRequestException("pick a different size");
        }
        if (body.qty() == null || body.qty() < 1 || body.qty() > item.qty()) {
            throw new BadRequestException("choose between 1 and " + item.qty());
        }
        String reason = TextSanitizer.cleanRequired(body.reason(), "reason", 500);
        if (reason.codePointCount(0, reason.length()) < 3) {
            throw new BadRequestException("tell us a little about why (at least 3 characters)");
        }
        List<UploadedImage> uploads = body.photos() == null ? List.of() : body.photos();
        if (uploads.size() > MAX_PHOTOS) {
            throw new BadRequestException("add at most " + MAX_PHOTOS + " photos");
        }
        // Each photo must sit in this customer's own upload folder and carry Cloudinary's signature.
        String folder = MediaService.exchangeFolder(userId);
        List<Map<String, String>> photos = new ArrayList<>();
        for (UploadedImage upload : uploads) {
            Map<String, String> p = new LinkedHashMap<>();
            String url = media.verify(upload, folder);
            p.put("publicId", upload.publicId());
            p.put("url", url);
            photos.add(p);
        }
        String photosJson = json.writeValueAsString(photos);
        UUID id;
        try {
            id = tx.execute(status -> {
                boolean live = jdbc.sql("select exists (select 1 from exchange_requests where order_item_id = :i and status not in ('REJECTED', 'CANCELLED'))")
                        .param("i", item.id()).query(Boolean.class).single();
                if (live) {
                    throw new ConflictException("you've already asked to exchange this item");
                }
                return jdbc.sql("""
                                insert into exchange_requests (order_id, order_item_id, user_id, qty, requested_size, reason, photos, status, created_at, updated_at)
                                values (:o, :i, :u, :q, :s, :r, cast(:photos as jsonb), 'REQUESTED', :now, :now) returning id""")
                        .param("o", order.id()).param("i", item.id()).param("u", userId).param("q", body.qty()).param("s", size)
                        .param("r", reason).param("photos", photosJson).param("now", Timestamp.from(now))
                        .query(UUID.class).single();
            });
        } catch (DuplicateKeyException e) {
            throw new ConflictException("you've already asked to exchange this item");
        }
        emails.requested(id);
        return new ExchangeView(id, number, item.name(), item.size(), size, body.qty(), ExchangeStatus.REQUESTED.name(), now,
                photos.stream().map(p -> p.get("url")).toList());
    }
}
