package com.daze.inventory;

import static com.daze.support.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.daze.ApiTestSupport;
import com.daze.support.TestBeans.MutableClock;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

class InventoryServiceTest extends ApiTestSupport {

    @Autowired InventoryService inventory;
    @Autowired TransactionTemplate tx;
    @Autowired MutableClock clock;

    UUID avocadoM;
    UUID avocadoL;
    UUID order;

    @BeforeEach
    void setUp() {
        resetInventory(jdbc);
        avocadoM = variant(jdbc, "avocado-set", "M");
        avocadoL = variant(jdbc, "avocado-set", "L");
        order = pendingOrder(jdbc, newUser(jdbc));
    }

    @AfterEach
    void tearDown() {
        clock.reset();
        resetInventory(jdbc);
    }

    private void reserve(UUID orderId, Map<UUID, Integer> lines) {
        tx.executeWithoutResult(s -> inventory.reserve(orderId, lines, clock.instant().plus(Duration.ofMinutes(15))));
    }

    @Test
    void reserveReducesAvailability() {
        reserve(order, Map.of(avocadoM, 3));
        assertThat(inventory.available(java.util.List.of(avocadoM))).containsEntry(avocadoM, 7);
    }

    @Test
    void reserveRefusesShortfallAndWritesNothing() {
        assertThatThrownBy(() -> reserve(order, Map.of(avocadoM, 11, avocadoL, 1)))
                .isInstanceOfSatisfying(OutOfStockException.class, e ->
                        assertThat(e.shortfalls()).containsExactly(new StockShortfall("avocado-set", "M", 11, 10)));
        assertThat(jdbc.sql("select count(*) from stock_reservations where order_id = ?").param(order).query(Long.class).single()).isZero();
    }

    @Test
    void reserveOutsideATransactionIsAProgrammingError() {
        assertThatThrownBy(() -> inventory.reserve(order, Map.of(avocadoM, 1), Instant.now()))
                .isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
    }

    @Test
    void expiredReservationNoLongerCounts() {
        reserve(order, Map.of(avocadoM, 4));
        clock.advance(Duration.ofMinutes(16));
        assertThat(inventory.available(java.util.List.of(avocadoM))).containsEntry(avocadoM, 10);
    }

    @Test
    void claimDecrementsAndConsumes() {
        addItem(jdbc, order, "avocado-set", "M", 2);
        reserve(order, Map.of(avocadoM, 2));
        Boolean claimed = tx.execute(s -> inventory.claimForPaidOrder(order));
        assertThat(claimed).isTrue();
        assertThat(stock(jdbc, "avocado-set", "M")).isEqualTo(8);
        assertThat(inventory.available(java.util.List.of(avocadoM))).containsEntry(avocadoM, 8);
        assertThat(jdbc.sql("select count(*) from stock_reservations where order_id = ? and consumed_at is not null")
                .param(order).query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void claimFailsWhenOthersHoldTheStock() {
        addItem(jdbc, order, "avocado-set", "M", 2);
        reserve(order, Map.of(avocadoM, 2));
        clock.advance(Duration.ofMinutes(16)); // our hold lapses
        UUID other = pendingOrder(jdbc, newUser(jdbc));
        reserve(other, Map.of(avocadoM, 10));   // someone else takes everything
        Boolean claimed = tx.execute(s -> inventory.claimForPaidOrder(order));
        assertThat(claimed).isFalse();
        assertThat(stock(jdbc, "avocado-set", "M")).isEqualTo(10);
    }

    @Test
    void releaseFreesTheHold() {
        reserve(order, Map.of(avocadoM, 5));
        tx.executeWithoutResult(s -> inventory.release(order));
        assertThat(inventory.available(java.util.List.of(avocadoM))).containsEntry(avocadoM, 10);
        assertThat(jdbc.sql("select count(*) from stock_reservations where order_id = ? and released_at is not null")
                .param(order).query(Long.class).single()).isEqualTo(1);
    }

    @SuppressWarnings("unused")
    private static Timestamp ts(Instant i) { return Timestamp.from(i); }

    @Test
    void takeRespectsOpenHolds() {
        jdbc.sql("update product_variants set stock = 2 where id = ?").param(avocadoL).update();
        reserve(order, Map.of(avocadoL, 2));
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> inventory.take(avocadoL, 1))).isInstanceOf(OutOfStockException.class);
        assertThat(jdbc.sql("select stock from product_variants where id = ?").param(avocadoL).query(Integer.class).single()).isEqualTo(2);
        tx.executeWithoutResult(s -> inventory.take(avocadoM, 3));
        assertThat(jdbc.sql("select stock from product_variants where id = ?").param(avocadoM).query(Integer.class).single()).isEqualTo(7);
    }

    @Test
    void restockAdds() {
        tx.executeWithoutResult(s -> inventory.restock(avocadoL, 2));
        assertThat(jdbc.sql("select stock from product_variants where id = ?").param(avocadoL).query(Integer.class).single()).isEqualTo(12);
    }
}
