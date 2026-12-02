package com.daze.admin.orders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.audit.AuditService.Actions;
import com.daze.support.Shipping;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class ShipmentAdminApiTest extends AdminOrdersTestSupport {

    private static LocalDate tomorrow() {
        return LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(1);
    }

    private String shipmentStatus(String number) {
        return jdbc.sql("select s.status from shipments s join orders o on o.id = s.order_id where o.number = :n order by s.created_at desc limit 1")
                .param("n", number).query(String.class).single();
    }

    @Test
    void createAndDownloadLabel() throws Exception {
        Paid p = paidOrder("avocado-set", "M", 1);
        String path = "/api/admin/orders/" + p.number() + "/shipment";
        admin.get(path + "/label").andExpect(status().isNotFound());
        JsonNode created = body(admin.post(path, Map.of()).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("MANIFESTED")).andExpect(jsonPath("$.orderNumber").value(p.number())));
        String waybill = created.path("waybill").asString();
        assertThat(waybill).isNotBlank();
        assertThat(delhivery.callsInTransaction.get()).isZero();
        // creating again hands back the same shipment
        admin.post(path, Map.of()).andExpect(status().isOk()).andExpect(jsonPath("$.waybill").value(waybill));
        assertThat(audits(Actions.LABEL_DOWNLOADED, p.number())).isZero(); // the 404 above left no row
        admin.get(path + "/label")
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"label-" + p.number() + ".pdf\""))
                .andExpect(result -> assertThat(new String(result.getResponse().getContentAsByteArray(), java.nio.charset.StandardCharsets.US_ASCII))
                        .startsWith("%PDF-").contains(waybill));
        assertThat(audits(Actions.LABEL_DOWNLOADED, p.number())).isEqualTo(1);
        admin.post("/api/admin/orders/DZ-1/shipment", Map.of()).andExpect(status().isNotFound());
    }

    @Test
    void recordExistingWaybill() throws Exception {
        Paid p = paidOrder("cherry-berry-top", "M", 1);
        String path = "/api/admin/orders/" + p.number() + "/shipment/record";
        admin.post(path, Map.of("waybill", "not a waybill!")).andExpect(status().isBadRequest());
        admin.post(path, Map.of("waybill", "WB7734001122")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("MANIFESTED")).andExpect(jsonPath("$.waybill").value("WB7734001122"));
        assertThat(delhivery.createCalls.get()).isZero();
        admin.post(path, Map.of("waybill", "WB7734001123")).andExpect(status().isConflict());
        assertThat(detail(p.number()).path("shipment").path("waybill").asString()).isEqualTo("WB7734001122");
    }

    @Test
    void pendingManualRefundBlocksShipping() throws Exception {
        Paid p = paidOrder("avocado-set", "S", 1);
        stepUp(admin, ADMIN_PASSWORD);
        razorpay.failNext.set(true);
        refund(p.number(), 10000, "late dispatch", false).andExpect(status().isServiceUnavailable());
        String path = "/api/admin/orders/" + p.number() + "/shipment";
        admin.post(path, Map.of()).andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value("settle the refund first"));
        admin.post(path + "/record", Map.of("waybill", "WB5551112223")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("settle the refund first"));
        assertThat(jdbc.sql("select count(*) from shipments s join orders o on o.id = s.order_id where o.number = :n").param("n", p.number())
                .query(Long.class).single()).isZero();
        assertThat(delhivery.createCalls.get()).isZero();
        assertThat(audits(Actions.SHIPMENT_RECORDED, p.number())).isZero();
        // the to-pack queue and the lists say so
        assertThat(toPackRow(p.number()).path("refundPending").asBoolean()).isTrue();
        String id = detail(p.number()).path("refunds").get(0).path("id").asString();
        admin.post("/api/admin/refunds/" + id + "/settle", Map.of("outcome", "FAILED")).andExpect(status().isOk());
        assertThat(toPackRow(p.number()).path("refundPending").asBoolean()).isFalse();
        admin.post(path, Map.of()).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("MANIFESTED"));
    }

    @Test
    void pendingAutomaticRefundDoesNotBlockShipping() throws Exception {
        Paid p = paidOrder("avocado-set", "S", 1);
        jdbc.sql("""
                        insert into refunds (order_id, razorpay_payment_id, amount_paise, reason, status, kind)
                        select id, 'pay_dup_' || number, total_paise, 'duplicate payment', 'PENDING', 'AUTO' from orders where number = :n""")
                .param("n", p.number()).update();
        assertThat(toPackRow(p.number()).path("refundPending").asBoolean()).isFalse();
        admin.post("/api/admin/orders/" + p.number() + "/shipment", Map.of()).andExpect(status().isOk());
    }

    private JsonNode toPackRow(String number) throws Exception {
        for (JsonNode row : body(admin.get("/api/admin/orders/to-pack"))) {
            if (number.equals(row.path("number").asString())) return row;
        }
        throw new AssertionError(number + " isn't in the to-pack queue");
    }

    @Test
    void cancelManifestedOnly() throws Exception {
        Paid p = paidOrder("lemonade-set", "M", 1);
        String path = "/api/admin/orders/" + p.number() + "/shipment";
        admin.post(path + "/cancel", Map.of("reason", "customer cancelled")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("only a shipment that hasn't been picked up can be marked cancelled"));
        admin.post(path, Map.of()).andExpect(status().isOk());
        admin.post(path + "/cancel", Map.of("reason", " ")).andExpect(status().isBadRequest());
        admin.post(path + "/cancel", Map.of("reason", "cancelled in the carrier dashboard")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(shipmentStatus(p.number())).isEqualTo("CANCELLED");
        assertThat(jdbc.sql("select s.failure_reason from shipments s join orders o on o.id = s.order_id where o.number = :n")
                .param("n", p.number()).query(String.class).single()).isEqualTo("cancelled in the carrier dashboard");
        // back on the to-pack list, and a new shipment can be made
        assertThat(body(admin.get("/api/admin/orders/to-pack")).findValuesAsString("number")).contains(p.number());
        clock.advance(java.time.Duration.ofMinutes(1));
        String waybill = body(admin.post(path, Map.of()).andExpect(status().isOk())).path("waybill").asString();
        tracker.apply(Shipping.inTransit(waybill, clock.instant()));
        admin.post(path + "/cancel", Map.of("reason", "too late")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("only a shipment that hasn't been picked up can be marked cancelled"));
        assertThat(shipmentStatus(p.number())).isEqualTo("IN_TRANSIT");
    }

    @Test
    void schedulePickupAndList() throws Exception {
        LocalDate day = tomorrow();
        admin.post("/api/admin/pickups", Map.of("date", day.toString(), "time", "14:30", "expectedCount", 3))
                .andExpect(status().isCreated());
        admin.post("/api/admin/pickups", Map.of("date", day.minusDays(2).toString(), "time", "14:30", "expectedCount", 3))
                .andExpect(status().isBadRequest());
        admin.post("/api/admin/pickups", Map.of("date", day.toString(), "time", "14:30", "expectedCount", 0))
                .andExpect(status().isBadRequest());
        JsonNode list = body(admin.get("/api/admin/pickups").andExpect(status().isOk()));
        assertThat(list.size()).isBetween(1, 20);
        JsonNode first = list.get(0);
        assertThat(first.path("date").asString()).isEqualTo(day.toString());
        assertThat(first.path("time").asString()).startsWith("14:30");
        assertThat(first.path("expectedCount").asInt()).isEqualTo(3);
        assertThat(first.path("pickupId").asString()).startsWith("PU-");
        assertThat(first.has("createdAt")).isTrue();
        for (int i = 0; i < 21; i++) {
            admin.post("/api/admin/pickups", Map.of("date", day.toString(), "time", "10:00", "expectedCount", 1)).andExpect(status().isCreated());
        }
        assertThat(body(admin.get("/api/admin/pickups")).size()).isEqualTo(20);
    }

    @Test
    void everyActionAudited() throws Exception {
        Paid a = paidOrder("avocado-set", "L", 1);
        Paid b = paidOrder("avocado-set", "L", 1);
        admin.post("/api/admin/orders/" + a.number() + "/shipment", Map.of()).andExpect(status().isOk());
        admin.post("/api/admin/orders/" + a.number() + "/shipment/cancel", Map.of("reason", "wrong size packed")).andExpect(status().isOk());
        admin.post("/api/admin/orders/" + b.number() + "/shipment/record", Map.of("waybill", "WB99887766")).andExpect(status().isOk());
        admin.post("/api/admin/pickups", Map.of("date", tomorrow().toString(), "time", "11:00", "expectedCount", 2)).andExpect(status().isCreated());
        assertThat(audits(Actions.SHIPMENT_CREATED, a.number())).isEqualTo(1);
        assertThat(audits(Actions.SHIPMENT_CANCELLED, a.number())).isEqualTo(1);
        assertThat(audits(Actions.SHIPMENT_RECORDED, b.number())).isEqualTo(1);
        assertThat(audits(Actions.PICKUP_SCHEDULED)).isEqualTo(1);
        // a refused action leaves no audit row
        admin.post("/api/admin/orders/" + a.number() + "/shipment/cancel", Map.of("reason", "again")).andExpect(status().isConflict());
        admin.post("/api/admin/orders/" + b.number() + "/shipment/record", Map.of("waybill", "WB1")).andExpect(status().isConflict());
        assertThat(audits(Actions.SHIPMENT_CANCELLED, a.number())).isEqualTo(1);
        assertThat(audits(Actions.SHIPMENT_RECORDED, b.number())).isEqualTo(1);
    }
}
