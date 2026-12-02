package com.daze.admin.orders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.audit.AuditService.Actions;
import com.daze.exchange.ExchangeAdminService;
import com.daze.support.Checkouts;
import com.daze.support.Shipping;
import com.daze.support.TestClient;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

class AdminOrdersApiTest extends AdminOrdersTestSupport {

    @Autowired ExchangeAdminService exchanges;

    private JsonNode list(String query) throws Exception {
        return json.readTree(admin.get("/api/admin/orders?" + query).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private static String q(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static List<String> numbers(JsonNode items) {
        List<String> out = new ArrayList<>();
        items.forEach(n -> out.add(n.path("number").asString()));
        return out;
    }

    @Test
    void listFiltersAndSearch() throws Exception {
        TestClient c = verified();
        String email = Checkouts.email(c, json);
        var first = Checkouts.place(c, json, "avocado-set", "M", 2);
        Checkouts.pay(c, first);
        var second = Checkouts.place(c, json, "cherry-berry-top", "S", 1);
        Checkouts.pay(c, second);
        var unpaid = Checkouts.place(c, json, "lemonade-set", "S", 1);

        JsonNode byNumber = list("q=" + q(first.number().toLowerCase()));
        assertThat(numbers(byNumber.path("items"))).contains(first.number()).doesNotContain(second.number());
        JsonNode row = byNumber.path("items").get(0);
        assertThat(row.path("number").asString()).isEqualTo(first.number());
        assertThat(row.path("status").asString()).isEqualTo("PAID");
        assertThat(row.path("label").asString()).isEqualTo("confirmed");
        assertThat(row.path("kind").asString()).isEqualTo("SALE");
        assertThat(row.path("customerName").asString()).isEqualTo("Riya Sharma");
        assertThat(row.path("email").asString()).isEqualTo(email);
        assertThat(row.path("totalPaise").asLong()).isEqualTo(first.amount());
        assertThat(row.path("itemCount").asInt()).isEqualTo(2);
        assertThat(row.path("shipmentStatus").isNull()).isTrue();
        assertThat(row.path("createdAt").asString()).isNotBlank();

        // partial email; unpaid orders are hidden unless asked for; newest first
        String part = email.substring(2, email.indexOf('@'));
        JsonNode byEmail = list("q=" + q(part.toUpperCase()));
        assertThat(numbers(byEmail.path("items"))).containsExactly(second.number(), first.number());
        assertThat(byEmail.path("total").asLong()).isEqualTo(2);
        assertThat(byEmail.path("page").asInt()).isZero();
        assertThat(byEmail.path("size").asInt()).isEqualTo(25);
        assertThat(numbers(list("status=ALL&q=" + q(part)).path("items"))).containsExactly(unpaid.number(), second.number(), first.number());
        assertThat(numbers(list("status=PENDING_PAYMENT&q=" + q(part)).path("items"))).containsExactly(unpaid.number());
        assertThat(list("kind=EXCHANGE&q=" + q(part)).path("total").asLong()).isZero();
        assertThat(list("kind=SALE&status=PAID&q=" + q(part)).path("total").asLong()).isEqualTo(2);

        // wildcards are literal
        assertThat(list("q=" + q("%")).path("total").asLong()).isZero();
        assertThat(list("q=" + q("_")).path("total").asLong()).isZero();
        assertThat(list("status=ALL&q=" + q(part.substring(0, 2) + "%")).path("total").asLong()).isZero();

        // dates are India days, both ends inclusive
        LocalDate today = LocalDate.ofInstant(Instant.now(), ZoneId.of("Asia/Kolkata"));
        assertThat(list("from=" + today + "&to=" + today + "&q=" + q(part)).path("total").asLong()).isEqualTo(2);
        assertThat(list("from=" + today.plusDays(1) + "&q=" + q(part)).path("total").asLong()).isZero();
        assertThat(list("to=" + today.minusDays(1) + "&q=" + q(part)).path("total").asLong()).isZero();

        admin.get("/api/admin/orders?status=SHIPPED").andExpect(status().isBadRequest());
        admin.get("/api/admin/orders?kind=GIFT").andExpect(status().isBadRequest());
        admin.get("/api/admin/orders?from=yesterday").andExpect(status().isBadRequest());
        // customers can't reach the admin API
        c.get("/api/admin/orders").andExpect(status().isForbidden());
    }

    private void refundRow(String number, String status, String kind) {
        jdbc.sql("""
                        insert into refunds (order_id, razorpay_payment_id, amount_paise, reason, status, kind)
                        select id, razorpay_payment_id, 1000, 'x', :s, :k from orders where number = :n""")
                .param("s", status).param("k", kind).param("n", number).update();
    }

    @Test
    void pendingRefundsFilter() throws Exception {
        Paid manual = paidOrder("avocado-set", "M", 1);
        refundRow(manual.number(), "PENDING", "MANUAL");
        refundRow(manual.number(), "PENDING", "AUTO"); // two pending rows, one order
        Paid auto = paidOrder("avocado-set", "S", 1);
        refundRow(auto.number(), "PENDING", "AUTO");
        jdbc.sql("update orders set status = 'EXPIRED' where number = :n").param("n", auto.number()).update();
        Paid settled = paidOrder("lemonade-set", "M", 1);
        refundRow(settled.number(), "SUCCEEDED", "MANUAL");
        refundRow(settled.number(), "FAILED", "MANUAL");
        try {
            // hidden statuses (here EXPIRED) are listed too
            List<String> pending = numbers(list("refund=PENDING").path("items"));
            assertThat(pending).contains(manual.number(), auto.number()).doesNotContain(settled.number()).doesNotHaveDuplicates();
            assertThat(numbers(list("refund=PENDING&q=" + q(manual.number())).path("items"))).containsExactly(manual.number());
            assertThat(numbers(list("refund=PENDING&status=EXPIRED").path("items"))).contains(auto.number()).doesNotContain(manual.number());
            // the overview's count is this list's total
            JsonNode overview = json.readTree(admin.get("/api/admin/overview").andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
            assertThat(overview.path("pendingRefunds").asLong()).isEqualTo(list("refund=PENDING").path("total").asLong());
            admin.get("/api/admin/orders?refund=SOON").andExpect(status().isBadRequest());
        } finally {
            jdbc.sql("delete from refunds where order_id in (select id from orders where number in (:n))")
                    .param("n", List.of(manual.number(), auto.number(), settled.number())).update();
        }
    }

    @Test
    void toPackListsPaidWithoutShipment() throws Exception {
        Paid waiting = paidOrder("avocado-set", "S", 1);
        Paid packed = paidOrder("avocado-set", "S", 1);
        shipments.create(packed.number());

        // a delivered order whose exchange replacement is ready to ship once the return arrives
        Paid delivered = paidOrder("avocado-set", "M", 1);
        String waybill = shipments.create(delivered.number()).waybill();
        tracker.apply(Shipping.delivered(waybill, clock.instant()));
        String itemId = json.readTree(delivered.customer().get("/api/account/orders/" + delivered.number()).andReturn().getResponse()
                .getContentAsString()).path("items").get(0).path("id").asString();
        String res = delivered.customer().post("/api/account/orders/" + delivered.number() + "/exchanges",
                        Map.of("itemId", itemId, "size", "L", "qty", 1, "reason", "a little tight"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID requestId = UUID.fromString(json.readTree(res).path("id").asString());
        exchanges.approve(requestId, null);
        String replacement = jdbc.sql("select o.number from orders o join exchange_requests r on r.replacement_order_id = o.id where r.id = :id")
                .param("id", requestId).query(String.class).single();
        JsonNode before = json.readTree(admin.get("/api/admin/orders/to-pack").andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(numbers(before)).contains(waiting.number()).doesNotContain(replacement, packed.number(), delivered.number());
        exchanges.markReceived(requestId);

        JsonNode toPack = json.readTree(admin.get("/api/admin/orders/to-pack").andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        List<String> numbers = numbers(toPack);
        assertThat(numbers).contains(waiting.number(), replacement).doesNotContain(packed.number(), delivered.number());
        assertThat(numbers.indexOf(waiting.number())).isLessThan(numbers.indexOf(replacement));
        List<Instant> created = new ArrayList<>();
        toPack.forEach(n -> created.add(Instant.parse(n.path("createdAt").asString())));
        assertThat(created).isSorted();
        toPack.forEach(n -> assertThat(n.path("status").asString()).isEqualTo("PAID"));

        // the replacement and the original point at each other
        JsonNode rep = detail(replacement);
        assertThat(rep.path("kind").asString()).isEqualTo("EXCHANGE");
        assertThat(rep.path("exchangeOf").asString()).isEqualTo(delivered.number());
        JsonNode orig = detail(delivered.number());
        assertThat(orig.path("replacementNumbers").get(0).asString()).isEqualTo(replacement);
        assertThat(orig.path("exchanges").get(0).path("status").asString()).isEqualTo("RECEIVED");
        assertThat(orig.path("exchanges").get(0).path("toSize").asString()).isEqualTo("L");
        assertThat(orig.path("exchanges").get(0).path("photoUrls").isArray()).isTrue();
        assertThat(orig.path("shipment").path("status").asString()).isEqualTo("DELIVERED");
        assertThat(orig.path("shipment").path("events").get(0).path("location").asString()).isEqualTo("Mumbai_Hub (Maharashtra)");
    }

    @Test
    void detailShowsEverythingAndIsAudited() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "avocado-set", "M", 2, "Riya ✿");
        Checkouts.pay(c, placed);
        admin.post("/api/admin/orders/" + placed.number() + "/notes", Map.of("body", "called her — ship monday")).andExpect(status().isCreated());
        stepUp(admin, ADMIN_PASSWORD);
        refund(placed.number(), 10000, "goodwill", false).andExpect(status().isCreated());
        String waybill = shipments.create(placed.number()).waybill();

        JsonNode d = detail(placed.number());
        assertThat(d.path("number").asString()).isEqualTo(placed.number());
        assertThat(d.path("status").asString()).isEqualTo("PAID");
        assertThat(d.path("label").asString()).isEqualTo("packed — waiting for pickup");
        assertThat(d.path("kind").asString()).isEqualTo("SALE");
        assertThat(d.path("totalPaise").asLong()).isEqualTo(placed.amount());
        assertThat(d.path("subtotalPaise").asLong()).isEqualTo(254800);
        assertThat(d.path("packagingName").asString()).isEqualTo("Riya ✿");
        assertThat(d.path("email").asString()).isEqualTo(Checkouts.email(c, json));
        assertThat(d.path("shipTo").path("name").asString()).isEqualTo("Riya Sharma");
        assertThat(d.path("shipTo").path("phone").asString()).isEqualTo("9284830809");
        assertThat(d.path("shipTo").path("pincode").asString()).isEqualTo("400050");
        assertThat(d.path("items").get(0).path("name").asString()).isEqualTo("Avocado Set");
        assertThat(d.path("items").get(0).path("qty").asInt()).isEqualTo(2);
        assertThat(d.path("payments")).hasSize(1);
        assertThat(d.path("payments").get(0).path("paymentId").asString()).startsWith("pay_");
        assertThat(d.path("payments").get(0).path("status").asString()).isEqualTo("AUTHORIZED");
        assertThat(d.path("refunds")).hasSize(1);
        assertThat(d.path("refunds").get(0).path("amountPaise").asLong()).isEqualTo(10000);
        assertThat(d.path("refunds").get(0).path("kind").asString()).isEqualTo("MANUAL");
        assertThat(d.path("refundablePaise").asLong()).isEqualTo(placed.amount() - 10000);
        assertThat(d.path("shipment").path("status").asString()).isEqualTo("MANIFESTED");
        assertThat(d.path("shipment").path("waybill").asString()).isEqualTo(waybill);
        assertThat(d.path("shipment").path("events").isArray()).isTrue();
        assertThat(d.path("exchanges")).isEmpty();
        assertThat(d.path("notes").get(0).path("authorName").asString()).isEqualTo("Disha Jain");
        assertThat(d.path("notes").get(0).path("body").asString()).isEqualTo("called her — ship monday");
        assertThat(d.path("exchangeOf").isNull()).isTrue();
        assertThat(d.path("replacementNumbers")).isEmpty();
        assertThat(audits(Actions.ORDER_VIEWED, placed.number())).isEqualTo(1);

        admin.get("/api/admin/orders/DZ-1").andExpect(status().isNotFound());
    }

    @Test
    void notesAreAudited() throws Exception {
        Paid p = paidOrder("lemonade-set", "M", 1);
        String notes = "/api/admin/orders/" + p.number() + "/notes";
        admin.post(notes, Map.of("body", "  wants it gift wrapped\nand a note  "))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.authorName").value("Disha Jain"))
                .andExpect(jsonPath("$.body").value("wants it gift wrapped\nand a note"));
        assertThat(audits(Actions.ORDER_NOTE_ADDED, p.number())).isEqualTo(1);
        admin.post(notes, Map.of("body", "   ")).andExpect(status().isBadRequest());
        admin.post(notes, Map.of("body", "x".repeat(1001))).andExpect(status().isBadRequest());
        admin.post(notes, Map.of("body", "x".repeat(1000))).andExpect(status().isCreated());
        admin.post("/api/admin/orders/DZ-1/notes", Map.of("body", "hello")).andExpect(status().isNotFound());
        assertThat(audits(Actions.ORDER_NOTE_ADDED, p.number())).isEqualTo(2);
        assertThat(detail(p.number()).path("notes")).hasSize(2);
    }
}
