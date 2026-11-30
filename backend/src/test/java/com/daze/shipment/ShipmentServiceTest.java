package com.daze.shipment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.daze.ApiTestSupport;
import com.daze.common.BadRequestException;
import com.daze.common.ConflictException;
import com.daze.settings.SettingsService;
import com.daze.shipping.DelhiveryRejectedException;
import com.daze.shipping.ShippingUnavailableException;
import com.daze.support.Checkouts;
import com.daze.support.FakeDelhiveryClient;
import com.daze.support.Fixtures;
import com.daze.support.LiveShipping;
import com.daze.support.TestBeans.MutableClock;
import com.daze.support.TestClient;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;

class ShipmentServiceTest extends ApiTestSupport {

    @Autowired ShipmentService shipments;
    @Autowired ActiveShipmentsFlag flag;
    @Autowired FakeDelhiveryClient delhivery;
    @Autowired SettingsService settings;
    @Autowired CacheManager caches;
    @Autowired MutableClock clock;

    @BeforeEach
    void live() {
        clock.reset();
        Fixtures.resetInventory(jdbc);
        LiveShipping.on(jdbc, settings, caches, delhivery);
    }

    @AfterEach
    void flat() {
        LiveShipping.off(jdbc, settings, caches, delhivery);
        clock.reset();
        Fixtures.resetInventory(jdbc);
    }

    private String paidOrder(String slug, String size, int qty) throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, slug, size, qty);
        Checkouts.pay(c, placed);
        return placed.number();
    }

    private long live(String number) {
        return jdbc.sql("select count(*) from shipments s join orders o on o.id = s.order_id where o.number = :n and s.status not in ('FAILED','CANCELLED')")
                .param("n", number).query(Long.class).single();
    }

    @Test
    void createsShipmentForPaidOrder() throws Exception {
        String number = paidOrder("avocado-set", "M", 2);
        ShipmentView view = shipments.create(number);
        assertThat(view.orderNumber()).isEqualTo(number);
        assertThat(view.status()).isEqualTo("MANIFESTED");
        assertThat(view.waybill()).isNotBlank();
        var req = delhivery.lastShipment.get();
        assertThat(req.orderNumber()).isEqualTo(number);
        assertThat(req.quantity()).isEqualTo(2);
        assertThat(req.weightGrams()).isEqualTo(800);
        assertThat(req.declaredValuePaise()).isEqualTo(254800);
        assertThat(req.pickupLocation()).isEqualTo("Daze Studio");
        assertThat(req.sellerName()).isEqualTo("Dazé");
        assertThat(req.lengthCm()).isEqualTo(30);
        assertThat(req.productsDesc()).isEqualTo("Avocado Set M x2");
        assertThat(delhivery.callsInTransaction.get()).isZero();
    }

    @Test
    void createTwiceReturnsSameShipment() throws Exception {
        String number = paidOrder("avocado-set", "S", 1);
        ShipmentView first = shipments.create(number);
        ShipmentView second = shipments.create(number);
        assertThat(second.waybill()).isEqualTo(first.waybill());
        assertThat(delhivery.createCalls.get()).isEqualTo(1);
    }

    @Test
    void concurrentCreateMakesOneShipment() throws Exception {
        String number = paidOrder("lemonade-set", "S", 1);
        delhivery.createDelayMs = 300;
        CountDownLatch start = new CountDownLatch(1);
        List<Object> results = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(2)) {
            List<Future<Object>> futures = List.of(
                    pool.submit(() -> { start.await(); try { return shipments.create(number); } catch (ConflictException e) { return e; } }),
                    pool.submit(() -> { start.await(); try { return shipments.create(number); } catch (ConflictException e) { return e; } }));
            start.countDown();
            for (Future<Object> f : futures) results.add(f.get());
        }
        assertThat(results).filteredOn(r -> r instanceof ShipmentView).isNotEmpty();
        assertThat(live(number)).isEqualTo(1);
        assertThat(delhivery.createCalls.get()).isEqualTo(1);
    }

    @Test
    void unpaidOrderIs409() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "avocado-set", "M", 1);
        assertThatThrownBy(() -> shipments.create(placed.number()))
                .isInstanceOf(ConflictException.class).hasMessage("only paid orders can be shipped");
        assertThat(delhivery.createCalls.get()).isZero();
    }

    @Test
    void rejectionMarksFailedAndAllowsRetry() throws Exception {
        String number = paidOrder("cherry-berry-top", "S", 1);
        delhivery.createFailureOnce.set(new DelhiveryRejectedException("pincode not serviceable"));
        assertThatThrownBy(() -> shipments.create(number)).isInstanceOf(DelhiveryRejectedException.class);
        assertThat(jdbc.sql("select failure_reason from shipments s join orders o on o.id = s.order_id where o.number = :n and s.status = 'FAILED'")
                .param("n", number).query(String.class).single()).isEqualTo("pincode not serviceable");
        assertThat(shipments.create(number).status()).isEqualTo("MANIFESTED");
    }

    @Test
    void staleCreatingIsRecovered() throws Exception {
        String number = paidOrder("pina-colada-pants", "M", 1);
        jdbc.sql("insert into shipments (order_id, status) select id, 'CREATING' from orders where number = :n").param("n", number).update();
        assertThatThrownBy(() -> shipments.create(number)).isInstanceOf(ConflictException.class);
        clock.advance(Duration.ofMinutes(3));
        assertThat(shipments.create(number).status()).isEqualTo("MANIFESTED");
        assertThat(jdbc.sql("select failure_reason from shipments s join orders o on o.id = s.order_id where o.number = :n and s.status = 'FAILED'")
                .param("n", number).query(String.class).single()).isEqualTo("interrupted");
    }

    @Test
    void missingPickupLocationIs503() throws Exception {
        String number = paidOrder("avocado-set", "L", 1);
        jdbc.sql("update site_settings set value = value || '{\"pickupLocation\": null}'::jsonb where key = 'shipping'").update();
        settings.evict();
        assertThatThrownBy(() -> shipments.create(number))
                .isInstanceOf(ShippingUnavailableException.class).hasMessage("set the delhivery pickup location first");
        assertThat(live(number)).isZero();
        assertThat(delhivery.createCalls.get()).isZero();
    }

    @Test
    void labelReturnsPdf() throws Exception {
        String number = paidOrder("avocado-set", "M", 1);
        shipments.create(number);
        byte[] pdf = shipments.label(number);
        assertThat(new String(pdf, 0, 4, java.nio.charset.StandardCharsets.US_ASCII)).isEqualTo("%PDF");
    }

    @Test
    void labelWithoutShipmentIs404() throws Exception {
        String number = paidOrder("avocado-set", "M", 1);
        assertThatThrownBy(() -> shipments.label(number)).isInstanceOf(com.daze.common.NotFoundException.class);
    }

    @Test
    void pickupInPastIs400() {
        LocalDate yesterday = LocalDate.now(clock.withZone(ZoneId.of("Asia/Kolkata"))).minusDays(2);
        assertThatThrownBy(() -> shipments.schedulePickup(yesterday, LocalTime.of(11, 0), 2)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> shipments.schedulePickup(LocalDate.now().plusDays(1), LocalTime.of(11, 0), 0))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void pickupRecorded() {
        LocalDate tomorrow = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(1);
        UUID id = shipments.schedulePickup(tomorrow, LocalTime.of(11, 0), 3);
        assertThat(jdbc.sql("select delhivery_pickup_id from pickup_requests where id = :id").param("id", id).query(String.class).single())
                .startsWith("PU-");
        assertThat(jdbc.sql("select expected_count from pickup_requests where id = :id").param("id", id).query(Integer.class).single())
                .isEqualTo(3);
    }

    @Test
    void createMarksActiveFlag() throws Exception {
        String number = paidOrder("lemonade-set", "M", 1);
        flag.clear();
        shipments.create(number);
        assertThat(flag.isActive()).isTrue();
    }

    @Test
    void unconfirmedCreateTellsAdminToCheckDelhivery() throws Exception {
        String number = paidOrder("avocado-set", "S", 1);
        delhivery.createFailureOnce.set(new ShippingUnavailableException());
        assertThatThrownBy(() -> shipments.create(number))
                .isInstanceOf(ShippingUnavailableException.class)
                .hasMessage("delhivery didn't confirm this shipment — check Delhivery One for " + number + " before trying again");
        assertThat(jdbc.sql("select failure_reason from shipments s join orders o on o.id = s.order_id where o.number = :n and s.status = 'FAILED'")
                .param("n", number).query(String.class).single()).contains("check Delhivery One");
    }

    @Test
    void lateCompletionDoesNotOverwriteRecoveredRow() throws Exception {
        String number = paidOrder("lemonade-set", "L", 1);
        delhivery.createDelayMs = 600;
        try (var pool = Executors.newSingleThreadExecutor()) {
            Future<Object> first = pool.submit(() -> { try { return shipments.create(number); } catch (ConflictException e) { return e; } });
            Thread.sleep(150);
            clock.advance(Duration.ofMinutes(3)); // the first attempt now looks abandoned
            ShipmentView second = shipments.create(number);
            Object late = first.get();
            assertThat(late).isInstanceOf(ConflictException.class);
            assertThat(((ConflictException) late).getMessage()).contains("record it");
            assertThat(second.status()).isEqualTo("MANIFESTED");
        }
        assertThat(jdbc.sql("select count(*) from shipments s join orders o on o.id = s.order_id where o.number = :n and s.status = 'MANIFESTED'")
                .param("n", number).query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void recordExistingWaybill() throws Exception {
        String number = paidOrder("cherry-berry-top", "M", 1);
        flag.clear();
        ShipmentView view = shipments.recordExisting(number, " 9876543210987 ");
        assertThat(view.status()).isEqualTo("MANIFESTED");
        assertThat(view.waybill()).isEqualTo("9876543210987");
        assertThat(flag.isActive()).isTrue();
        assertThat(delhivery.createCalls.get()).isZero();
        assertThatThrownBy(() -> shipments.recordExisting(number, "1111111111111")).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> shipments.recordExisting(number, " ")).isInstanceOf(BadRequestException.class);
    }
}
