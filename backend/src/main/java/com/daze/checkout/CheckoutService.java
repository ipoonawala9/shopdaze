package com.daze.checkout;

import com.daze.cart.CartService;
import com.daze.cart.dto.CartView;
import com.daze.checkout.dto.CheckoutQuote;
import com.daze.checkout.dto.CheckoutSession;
import com.daze.checkout.dto.PlaceOrderRequest;
import com.daze.checkout.dto.QuoteRequest;
import com.daze.common.BadRequestException;
import com.daze.common.ForbiddenException;
import com.daze.common.GoneException;
import com.daze.common.NotFoundException;
import com.daze.common.PaymentsUnavailableException;
import com.daze.common.TextSanitizer;
import com.daze.common.TooManyRequestsException;
import com.daze.common.UnauthorizedException;
import com.daze.inventory.InventoryService;
import com.daze.order.OrderExpiryFlag;
import com.daze.order.OrderNumbers;
import com.daze.payment.RazorpayClient;
import com.daze.payment.RazorpayProperties;
import com.daze.security.RateLimitPolicy;
import com.daze.security.RateLimiter;
import com.daze.settings.SettingsService;
import com.daze.shipping.ShippingMethod;
import com.daze.shipping.ShippingOption;
import com.daze.shipping.ShippingQuoter;
import com.daze.user.AccountService;
import com.daze.user.User;
import com.daze.user.UserRepository;
import com.daze.user.dto.AddressDto;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Turns the server bag into a PENDING_PAYMENT order with stock held for 15 minutes, then creates
 * the matching Razorpay order. The Razorpay call runs between two short transactions, never inside one.
 */
@Service
public class CheckoutService {

    public static final Duration HOLD = Duration.ofMinutes(15);
    private static final RateLimitPolicy PLACE = new RateLimitPolicy("checkout", 10, Duration.ofHours(1));

    private record OrderRow(UUID id, String number, String status, long total, String razorpayOrderId, Instant expiresAt,
            String phone, String fingerprint) {}

    private final CartService carts;
    private final AccountService accounts;
    private final UserRepository users;
    private final ShippingQuoter quoter;
    private final InventoryService inventory;
    private final OrderNumbers numbers;
    private final OrderExpiryFlag expiry;
    private final RazorpayClient razorpay;
    private final RazorpayProperties razorpayKeys;
    private final SettingsService settings;
    private final RateLimiter limiter;
    private final TransactionTemplate tx;
    private final JdbcClient jdbc;
    private final Clock clock;

    public CheckoutService(CartService carts, AccountService accounts, UserRepository users, ShippingQuoter quoter,
            InventoryService inventory, OrderNumbers numbers, OrderExpiryFlag expiry, RazorpayClient razorpay,
            RazorpayProperties razorpayKeys, SettingsService settings, RateLimiter limiter, TransactionTemplate tx,
            JdbcClient jdbc, Clock clock) {
        this.carts = carts;
        this.accounts = accounts;
        this.users = users;
        this.quoter = quoter;
        this.inventory = inventory;
        this.numbers = numbers;
        this.expiry = expiry;
        this.razorpay = razorpay;
        this.razorpayKeys = razorpayKeys;
        this.settings = settings;
        this.limiter = limiter;
        this.tx = tx;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public CheckoutQuote quote(UUID userId, QuoteRequest req) {
        CartView cart = carts.get(userId);
        String pincode = req.addressId() != null ? accounts.address(userId, req.addressId()).pincode() : req.pincode();
        ShippingMethod method = req.shippingMethod() == null ? ShippingMethod.STANDARD : req.shippingMethod();
        if (pincode == null || pincode.isBlank() || cart.lines().isEmpty()) {
            return new CheckoutQuote(cart, List.of(), method, 0, cart.subtotal());
        }
        List<ShippingOption> options = quoter.options(pincode, cart.subtotal(), weightGrams(userId));
        long fee = feeFor(options, method);
        return new CheckoutQuote(cart, options, method, fee, cart.subtotal() + fee);
    }

    public CheckoutSession placeOrder(UUID userId, PlaceOrderRequest req) {
        User user = users.findById(userId).orElseThrow(UnauthorizedException::new);
        if (user.getEmailVerifiedAt() == null) {
            throw new ForbiddenException("please confirm your email before paying");
        }
        CartView cart = carts.get(userId);
        String fingerprint = fingerprint(cart, req);
        Optional<OrderRow> existing = findByKey(userId, req.idempotencyKey());
        if (existing.isPresent()) {
            return retry(existing.get(), fingerprint, user);
        }
        // Retries of the same attempt (above) don't count; only genuinely new orders do.
        if (!limiter.tryConsume(userId.toString(), PLACE)) {
            throw new TooManyRequestsException();
        }
        if (cart.lines().isEmpty()) {
            throw new BadRequestException("your bag is empty");
        }
        if (!cart.checkoutReady()) {
            throw new CartProblemException(cart);
        }
        AddressDto address = resolveAddress(userId, req);
        String packagingName = TextSanitizer.cleanOptional(req.packagingName(), "packaging name", 40);
        if (packagingName == null) {
            packagingName = firstName(user);
        }
        long shippingFee = feeFor(quoter.options(address.pincode(), cart.subtotal(), weightGrams(userId)), req.shippingMethod());

        Instant now = clock.instant();
        String finalPackagingName = packagingName;
        UUID orderId;
        try {
            orderId = tx.execute(status -> {
                // Lock the bag so it can't change under us, then make sure it's still what was checked above.
                jdbc.sql("select id from carts where user_id = :user for update").param("user", user.getId()).query(UUID.class).list();
                CartView locked = carts.get(user.getId());
                if (!locked.checkoutReady()) {
                    throw new CartProblemException(locked);
                }
                if (!fingerprint(locked, req).equals(fingerprint)) {
                    throw new CheckoutChangedException();
                }
                cancelOtherPendingOrders(user.getId());
                return insertOrder(user, req, address, finalPackagingName, shippingFee, now, fingerprint);
            });
        } catch (DuplicateKeyException e) {
            // A concurrent request with the same idempotency key won the insert; return its order.
            return retry(findByKey(userId, req.idempotencyKey()).orElseThrow(), fingerprint, user);
        }
        return attachRazorpay(load(orderId), user);
    }

    public CheckoutSession session(UUID userId, String number) {
        User user = users.findById(userId).orElseThrow(UnauthorizedException::new);
        OrderRow order = jdbc.sql(SELECT_ORDER + " where o.user_id = :user and o.number = :number")
                .param("user", userId).param("number", number).query(this::row).optional()
                .orElseThrow(NotFoundException::new);
        return resume(order, user);
    }

    /** Same key again: same contents resumes the order; changed contents cancel it; paid orders are never "expired". */
    private CheckoutSession retry(OrderRow order, String fingerprint, User user) {
        if (isSettled(order)) {
            throw new AlreadyPaidException(order.number(), order.status());
        }
        boolean live = "PENDING_PAYMENT".equals(order.status()) && order.expiresAt().isAfter(clock.instant());
        if (live && !fingerprint.equals(order.fingerprint())) {
            cancel(order.id());
            throw new CheckoutChangedException();
        }
        return resume(order, user);
    }

    private CheckoutSession resume(OrderRow order, User user) {
        if (isSettled(order)) {
            throw new AlreadyPaidException(order.number(), order.status());
        }
        if (!"PENDING_PAYMENT".equals(order.status()) || !order.expiresAt().isAfter(clock.instant())) {
            throw new GoneException("this checkout has expired — your bag is still saved");
        }
        return attachRazorpay(order, user);
    }

    private static boolean isSettled(OrderRow order) {
        return "PAID".equals(order.status()) || "REFUNDED".equals(order.status()) || "NEEDS_ATTENTION".equals(order.status());
    }

    private void cancel(UUID orderId) {
        tx.executeWithoutResult(status -> {
            inventory.release(orderId);
            jdbc.sql("update orders set status = 'CANCELLED', updated_at = now() where id = :id and status = 'PENDING_PAYMENT'")
                    .param("id", orderId).update();
        });
    }

    /** A shopper has one open checkout at a time: a new one frees the holds of any earlier unpaid attempt. */
    private void cancelOtherPendingOrders(UUID userId) {
        jdbc.sql("select id from orders where user_id = :user and status = 'PENDING_PAYMENT' for update")
                .param("user", userId).query(UUID.class).list()
                .forEach(id -> {
                    inventory.release(id);
                    jdbc.sql("update orders set status = 'CANCELLED', updated_at = now() where id = :id").param("id", id).update();
                });
    }

    /** What this attempt would buy: priced lines, destination, delivery method and packaging name. */
    private static String fingerprint(CartView cart, PlaceOrderRequest req) {
        StringBuilder sb = new StringBuilder();
        cart.lines().stream()
                .map(l -> l.slug() + "|" + l.size() + "|" + l.qty() + "|" + l.unitPrice())
                .sorted().forEach(s -> sb.append(s).append(';'));
        if (req.addressId() != null) {
            sb.append("addr:").append(req.addressId());
        } else if (req.address() != null) {
            var a = req.address();
            sb.append("new:").append(a.name()).append('|').append(a.phone()).append('|').append(a.line1()).append('|')
                    .append(a.line2()).append('|').append(a.city()).append('|').append(a.state()).append('|').append(a.pincode());
        }
        sb.append("|method:").append(req.shippingMethod()).append("|pack:").append(TextSanitizer.cleanName(req.packagingName()));
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(sb.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private UUID insertOrder(User user, PlaceOrderRequest req, AddressDto a, String packagingName, long shippingFee, Instant now,
            String fingerprint) {
        long subtotal = jdbc.sql("""
                        select coalesce(sum(pp.price_paise * ci.qty), 0) from carts c join cart_items ci on ci.cart_id = c.id
                        join product_variants v on v.id = ci.variant_id join products p on p.id = v.product_id
                        join product_prices pp on pp.product_id = p.id where c.user_id = :user""")
                .param("user", user.getId()).query(Long.class).single();
        UUID orderId = jdbc.sql("""
                        insert into orders (number, user_id, status, subtotal_paise, shipping_paise, total_paise, shipping_method,
                          packaging_name, contact_email, ship_name, ship_phone, ship_line1, ship_line2, ship_city, ship_state,
                          ship_pincode, idempotency_key, expires_at, created_at, updated_at, checkout_fingerprint)
                        values (:number, :user, 'PENDING_PAYMENT', :subtotal, :shipping, :total, :method, :packaging, :email,
                          :name, :phone, :line1, :line2, :city, :state, :pincode, :key, :expires, :now, :now, :fingerprint)
                        returning id""")
                .param("number", numbers.next()).param("user", user.getId())
                .param("subtotal", subtotal).param("shipping", shippingFee).param("total", subtotal + shippingFee)
                .param("method", req.shippingMethod().name()).param("packaging", packagingName).param("email", user.getEmail())
                .param("name", a.name()).param("phone", a.phone()).param("line1", a.line1()).param("line2", a.line2())
                .param("city", a.city()).param("state", a.state()).param("pincode", a.pincode())
                .param("key", req.idempotencyKey()).param("expires", Timestamp.from(now.plus(HOLD))).param("now", Timestamp.from(now))
                .param("fingerprint", fingerprint)
                .query(UUID.class).single();
        jdbc.sql("""
                        insert into order_items (order_id, product_id, variant_id, product_name, slug, size, image_url,
                          unit_price_paise, mrp_paise, qty, hsn_code, line_total_paise)
                        select :order, p.id, v.id, p.name, p.slug, v.size,
                          (select i.url from product_images i where i.product_id = p.id and i.kind = 'IMAGE' order by i.sort_order limit 1),
                          pp.price_paise, p.mrp_paise, ci.qty, p.hsn_code, pp.price_paise * ci.qty
                        from carts c join cart_items ci on ci.cart_id = c.id join product_variants v on v.id = ci.variant_id
                        join products p on p.id = v.product_id join product_prices pp on pp.product_id = p.id
                        where c.user_id = :user order by ci.position""")
                .param("order", orderId).param("user", user.getId()).update();
        Map<UUID, Integer> qty = new HashMap<>();
        jdbc.sql("select variant_id, qty from order_items where order_id = :order").param("order", orderId)
                .query((rs, i) -> qty.merge(rs.getObject("variant_id", UUID.class), rs.getInt("qty"), Integer::sum)).list();
        inventory.reserve(orderId, qty, now.plus(HOLD));
        return orderId;
    }

    private CheckoutSession attachRazorpay(OrderRow order, User user) {
        String razorpayOrderId = order.razorpayOrderId();
        if (razorpayOrderId == null) {
            try {
                razorpayOrderId = razorpay.createOrder(order.total(), order.number(), Map.of("order_number", order.number())).id();
            } catch (PaymentsUnavailableException e) {
                tx.executeWithoutResult(status -> {
                    inventory.release(order.id());
                    jdbc.sql("update orders set status = 'CANCELLED', updated_at = now() where id = :id and status = 'PENDING_PAYMENT'")
                            .param("id", order.id()).update();
                });
                throw e;
            }
            String created = razorpayOrderId;
            int updated = jdbc.sql("update orders set razorpay_order_id = :rz, updated_at = now() where id = :id and razorpay_order_id is null")
                    .param("rz", created).param("id", order.id()).update();
            if (updated == 0) {
                razorpayOrderId = load(order.id()).razorpayOrderId(); // another request attached one first
            }
            expiry.markPending();
        }
        return new CheckoutSession(order.number(), razorpayOrderId, order.total(), "INR", razorpayKeys.keyId(),
                settings.business().legalName(), new CheckoutSession.Prefill(user.getFullName(), user.getEmail(), order.phone()),
                order.expiresAt());
    }

    private AddressDto resolveAddress(UUID userId, PlaceOrderRequest req) {
        if (req.addressId() != null) {
            return accounts.address(userId, req.addressId());
        }
        if (req.address() == null) {
            throw new BadRequestException("add a delivery address");
        }
        return req.shouldSaveAddress() ? accounts.createAddress(userId, req.address()) : AccountService.normalise(req.address());
    }

    private int weightGrams(UUID userId) {
        return jdbc.sql("""
                        select coalesce(sum(p.weight_grams * ci.qty), 0) from carts c join cart_items ci on ci.cart_id = c.id
                        join product_variants v on v.id = ci.variant_id join products p on p.id = v.product_id where c.user_id = :user""")
                .param("user", userId).query(Integer.class).single();
    }

    private static long feeFor(List<ShippingOption> options, ShippingMethod method) {
        return options.stream().filter(o -> o.method() == method).findFirst()
                .orElseThrow(() -> new BadRequestException("that delivery option isn't available")).feePaise();
    }

    private static String firstName(User user) {
        String n = user.getFullName().strip();
        int space = n.indexOf(' ');
        return space > 0 ? n.substring(0, space) : n;
    }

    private static final String SELECT_ORDER =
            "select o.id, o.number, o.status, o.total_paise, o.razorpay_order_id, o.expires_at, o.ship_phone, o.checkout_fingerprint from orders o";

    private Optional<OrderRow> findByKey(UUID userId, UUID key) {
        return jdbc.sql(SELECT_ORDER + " where o.user_id = :user and o.idempotency_key = :key")
                .param("user", userId).param("key", key).query(this::row).optional();
    }

    private OrderRow load(UUID orderId) {
        return jdbc.sql(SELECT_ORDER + " where o.id = :id").param("id", orderId).query(this::row).single();
    }

    private OrderRow row(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new OrderRow(rs.getObject("id", UUID.class), rs.getString("number"), rs.getString("status"),
                rs.getLong("total_paise"), rs.getString("razorpay_order_id"), rs.getTimestamp("expires_at").toInstant(),
                rs.getString("ship_phone"), rs.getString("checkout_fingerprint"));
    }
}
