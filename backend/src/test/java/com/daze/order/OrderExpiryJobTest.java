package com.daze.order;

import static com.daze.support.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.daze.ApiTestSupport;
import com.daze.inventory.InventoryService;
import com.daze.support.Checkouts;
import com.daze.support.TestBeans.MutableClock;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class OrderExpiryJobTest extends ApiTestSupport {

    @Autowired OrderExpiryJob job;
    @Autowired OrderExpiryFlag flag;
    @Autowired InventoryService inventory;
    @Autowired MutableClock clock;

    @BeforeEach
    @AfterEach
    void reset() {
        clock.reset();
        resetInventory(jdbc);
        jdbc.sql("update orders set status = 'CANCELLED' where status = 'PENDING_PAYMENT'").update();
    }

    private String status(String number) {
        return jdbc.sql("select status from orders where number = ?").param(number).query(String.class).single();
    }

    @Test
    void expiresOverdueOrdersAndReleasesStock() throws Exception {
        var placed = Checkouts.place(verified(), json, "avocado-set", "M", 3);
        assertThat(inventory.available(List.of(variant(jdbc, "avocado-set", "M")))).containsValue(7);
        clock.advance(Duration.ofMinutes(16));
        assertThat(job.run()).isEqualTo(OrderExpiryJob.Result.RAN);
        assertThat(status(placed.number())).isEqualTo("EXPIRED");
        assertThat(inventory.available(List.of(variant(jdbc, "avocado-set", "M")))).containsValue(10);
    }

    @Test
    void leavesFreshOrdersAlone() throws Exception {
        var placed = Checkouts.place(verified(), json, "avocado-set", "S", 1);
        clock.advance(Duration.ofMinutes(5));
        job.run();
        assertThat(status(placed.number())).isEqualTo("PENDING_PAYMENT");
        assertThat(flag.isPending()).isTrue();
    }

    @Test
    void idleWhenNothingPending() {
        flag.markPending();
        assertThat(job.run()).isEqualTo(OrderExpiryJob.Result.RAN);
        assertThat(flag.isPending()).isFalse();
        assertThat(job.run()).isEqualTo(OrderExpiryJob.Result.SKIPPED);
    }

    @Test
    void markPendingWakesItUp() {
        job.run();
        flag.markPending();
        assertThat(job.run()).isEqualTo(OrderExpiryJob.Result.RAN);
    }
}
