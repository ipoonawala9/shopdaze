package com.daze.shipment;

import com.daze.common.BadRequestException;
import com.daze.common.NotFoundException;
import com.daze.exchange.ExchangeAdminService;
import com.daze.exchange.ExchangeView;
import com.daze.settings.SettingsService;
import com.daze.shipping.DelhiveryClient.TrackingEvent;
import com.daze.shipping.DelhiveryClient.TrackingSnapshot;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * End-to-end tests only (profile "e2e"): lets browser tests do the shop's side (ship an order, move it
 * along Delhivery's statuses, approve an exchange) until Plan 4's admin exists. Never active in production.
 */
@Profile("e2e")
@RestController
public class TestShippingController {

    private static final Map<String, String[]> STATUSES = Map.of(
            "IN_TRANSIT", new String[] {"UD", "In Transit"},
            "OUT_FOR_DELIVERY", new String[] {"UD", "Dispatched"},
            "DELIVERED", new String[] {"DL", "Delivered"});

    private final ShipmentService shipments;
    private final ShipmentTracker tracker;
    private final ExchangeAdminService exchanges;
    private final SettingsService settings;
    private final JdbcClient jdbc;
    private final Clock clock;

    public TestShippingController(ShipmentService shipments, ShipmentTracker tracker, ExchangeAdminService exchanges,
            SettingsService settings, JdbcClient jdbc, Clock clock) {
        this.shipments = shipments;
        this.tracker = tracker;
        this.exchanges = exchanges;
        this.settings = settings;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @PostMapping("/api/test/orders/{number}/ship")
    ShipmentView ship(@PathVariable String number) {
        if (settings.shipping().pickupLocation() == null) {
            jdbc.sql("update site_settings set value = value || '{\"pickupLocation\": \"Daze E2E\"}'::jsonb where key = 'shipping'").update();
            settings.evict();
        }
        return shipments.create(number);
    }

    @PostMapping("/api/test/orders/{number}/tracking")
    Map<String, Boolean> tracking(@PathVariable String number, @RequestBody Map<String, String> body) {
        String[] status = STATUSES.get(body.getOrDefault("status", ""));
        if (status == null) {
            throw new BadRequestException("status must be IN_TRANSIT, OUT_FOR_DELIVERY or DELIVERED");
        }
        String waybill = shipments.view(number).map(ShipmentView::waybill).orElseThrow(NotFoundException::new);
        Instant now = clock.instant();
        String location = "Mumbai_Hub (Maharashtra)";
        tracker.apply(new TrackingSnapshot(waybill, status[0], status[1], now, location,
                List.of(new TrackingEvent(now, status[1], location, status[1]))));
        return Map.of("ok", true);
    }

    @PostMapping("/api/test/exchanges/latest/approve")
    ExchangeView approveLatest(@RequestParam String email) {
        UUID id = jdbc.sql("""
                        select r.id from exchange_requests r join users u on u.id = r.user_id
                        where lower(u.email) = lower(:e) order by r.created_at desc limit 1""")
                .param("e", email).query(UUID.class).optional().orElseThrow(NotFoundException::new);
        return exchanges.approve(id, null);
    }
}
