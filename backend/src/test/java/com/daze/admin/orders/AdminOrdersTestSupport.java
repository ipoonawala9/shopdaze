package com.daze.admin.orders;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.email.LoggingEmailSender;
import com.daze.settings.SettingsService;
import com.daze.shipment.ShipmentService;
import com.daze.shipment.ShipmentTracker;
import com.daze.support.AdminTestSupport;
import com.daze.support.Checkouts;
import com.daze.support.FakeDelhiveryClient;
import com.daze.support.Fixtures;
import com.daze.support.LiveShipping;
import com.daze.support.TestBeans.FakeRazorpayClient;
import com.daze.support.TestClient;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/** A signed-in admin, live (fake) shipping and helpers for paid orders. */
abstract class AdminOrdersTestSupport extends AdminTestSupport {

    @Autowired ShipmentService shipments;
    @Autowired ShipmentTracker tracker;
    @Autowired FakeDelhiveryClient delhivery;
    @Autowired SettingsService settings;
    @Autowired CacheManager caches;
    @Autowired FakeRazorpayClient razorpay;
    @Autowired LoggingEmailSender emails;

    UUID actor;
    TestClient admin;

    record Paid(TestClient customer, String number, long amount, String email) {}

    @BeforeEach
    void adminAndLiveShipping() throws Exception {
        clock.reset();
        razorpay.reset();
        Fixtures.resetInventory(jdbc);
        LiveShipping.on(jdbc, settings, caches, delhivery);
        String email = uniqueAdminEmail();
        String secret = createAdmin(email, ADMIN_PASSWORD);
        actor = adminId(email);
        admin = signInAdmin(email, ADMIN_PASSWORD, secret);
    }

    @AfterEach
    void cleanUp() {
        LiveShipping.off(jdbc, settings, caches, delhivery);
        Fixtures.resetInventory(jdbc);
        razorpay.reset();
        clock.reset();
    }

    Paid paidOrder(String slug, String size, int qty) throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, slug, size, qty);
        Checkouts.pay(c, placed);
        return new Paid(c, placed.number(), placed.amount(), Checkouts.email(c, json));
    }

    ResultActions refund(String number, long amount, String reason, boolean restock) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("amountPaise", amount);
        body.put("reason", reason);
        body.put("restock", restock);
        return admin.post("/api/admin/orders/" + number + "/refunds", body);
    }

    JsonNode detail(String number) throws Exception {
        return json.readTree(admin.get("/api/admin/orders/" + number).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    long audits(String action, String entityId) {
        return jdbc.sql("select count(*) from audit_log where admin_user_id = :a and action = :act and entity_id = :e")
                .param("a", actor).param("act", action).param("e", entityId).query(Long.class).single();
    }

    long audits(String action) {
        return jdbc.sql("select count(*) from audit_log where admin_user_id = :a and action = :act")
                .param("a", actor).param("act", action).query(Long.class).single();
    }

    String orderStatus(String number) {
        return jdbc.sql("select status from orders where number = :n").param("n", number).query(String.class).single();
    }

    String paymentStatus(String number) {
        return jdbc.sql("select p.status from payments p join orders o on o.razorpay_payment_id = p.razorpay_payment_id where o.number = :n")
                .param("n", number).query(String.class).single();
    }
}
