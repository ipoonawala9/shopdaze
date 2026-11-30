package com.daze.exchange;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.email.LoggingEmailSender;
import com.daze.support.Checkouts;
import com.daze.support.TestClient;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ExchangeApiTest extends ExchangeTestSupport {

    @Autowired LoggingEmailSender emails;
    @Autowired ExchangeAdminService admin;

    private String url() {
        return "/api/account/orders/" + number + "/exchanges";
    }

    private long requests() {
        return jdbc.sql("select count(*) from exchange_requests r join orders o on o.id = r.order_id where o.number = :n")
                .param("n", number).query(Long.class).single();
    }

    @Test
    void requestWithinWindow201() throws Exception {
        clock.advance(Duration.ofHours(47));
        customer.post(url(), body(itemId, "L", 1, "a little tight on the waist"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderNumber").value(number))
                .andExpect(jsonPath("$.productName").value("Avocado Set"))
                .andExpect(jsonPath("$.fromSize").value("M"))
                .andExpect(jsonPath("$.toSize").value("L"))
                .andExpect(jsonPath("$.qty").value(1))
                .andExpect(jsonPath("$.status").value("REQUESTED"));
        assertThat(emails.count("hey.shopdaze@gmail.com", "exchange request " + number + ": Avocado Set M → L")).isEqualTo(1);
        assertThat(emails.count(email, "we've got your exchange request")).isEqualTo(1);
        customer.get("/api/account/orders/" + number)
                .andExpect(jsonPath("$.kind").value("SALE"))
                .andExpect(jsonPath("$.items[0].exchange.status").value("REQUESTED"))
                .andExpect(jsonPath("$.items[0].exchange.requestedSize").value("L"))
                .andExpect(jsonPath("$.items[0].exchange.eligible").value(false));
    }

    @Test
    void deliveredOrderIsEligibleWithDeadline() throws Exception {
        customer.get("/api/account/orders/" + number)
                .andExpect(jsonPath("$.items[0].exchange.eligible").value(true))
                .andExpect(jsonPath("$.items[0].exchange.deadline").isNotEmpty())
                .andExpect(jsonPath("$.items[0].exchange.status").doesNotExist());
    }

    @Test
    void windowClosesAfter48Hours() throws Exception {
        clock.advance(Duration.ofHours(48).plusSeconds(1));
        customer.post(url(), body(itemId, "L", 1, "too tight")).andExpect(status().isGone())
                .andExpect(jsonPath("$.detail").value("the 48-hour exchange window for this order has closed"));
        assertThat(requests()).isZero();
        customer.get("/api/account/orders/" + number).andExpect(jsonPath("$.items[0].exchange.eligible").value(false));
    }

    @Test
    void beforeDeliveryIs409() throws Exception {
        var placed = Checkouts.place(customer, json, "lemonade-set", "S", 1);
        Checkouts.pay(customer, placed);
        shipments.create(placed.number());
        String item = json.readTree(customer.get("/api/account/orders/" + placed.number()).andReturn().getResponse().getContentAsString())
                .path("items").get(0).path("id").asString();
        customer.post("/api/account/orders/" + placed.number() + "/exchanges", body(item, "M", 1, "too small"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("exchanges open once your order is delivered"));
    }

    @Test
    void otherCustomersOrderIs404() throws Exception {
        TestClient other = verified();
        other.post(url(), body(itemId, "L", 1, "not mine")).andExpect(status().isNotFound());
        assertThat(requests()).isZero();
    }

    @Test
    void itemFromAnotherOrderIs404() throws Exception {
        customer.post(url(), body(UUID.randomUUID().toString(), "L", 1, "too tight")).andExpect(status().isNotFound());
    }

    @Test
    void sameSizeIs400() throws Exception {
        customer.post(url(), body(itemId, "M", 1, "too tight")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("pick a different size"));
    }

    @Test
    void unknownSizeIs400() throws Exception {
        customer.post(url(), body(itemId, "XXL", 1, "too tight")).andExpect(status().isBadRequest());
    }

    @Test
    void qtyAboveLineIs400() throws Exception {
        customer.post(url(), body(itemId, "L", 3, "too tight")).andExpect(status().isBadRequest());
        customer.post(url(), body(itemId, "L", 0, "too tight")).andExpect(status().isBadRequest());
        assertThat(requests()).isZero();
    }

    @Test
    void blankReasonIs400() throws Exception {
        customer.post(url(), body(itemId, "L", 1, "   ")).andExpect(status().isBadRequest());
        customer.post(url(), body(itemId, "L", 1, "ok")).andExpect(status().isBadRequest());
        assertThat(requests()).isZero();
    }

    @Test
    void secondRequestForSameLineIs409() throws Exception {
        customer.post(url(), body(itemId, "L", 1, "too tight")).andExpect(status().isCreated());
        customer.post(url(), body(itemId, "S", 1, "changed my mind")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("you've already asked to exchange this item"));
        assertThat(requests()).isEqualTo(1);
    }

    @Test
    void replacementOrderCannotBeExchanged() throws Exception {
        String id = json.readTree(customer.post(url(), body(itemId, "L", 1, "too tight")).andReturn().getResponse().getContentAsString())
                .path("id").asString();
        admin.approve(UUID.fromString(id), "ok");
        admin.markReceived(UUID.fromString(id));
        String replacement = jdbc.sql("select o.number from orders o join exchange_requests r on r.replacement_order_id = o.id where r.id = ?::uuid")
                .param(id).query(String.class).single();
        deliverExisting(replacement);
        String item = json.readTree(customer.get("/api/account/orders/" + replacement).andReturn().getResponse().getContentAsString())
                .path("items").get(0).path("id").asString();
        customer.get("/api/account/orders/" + replacement).andExpect(jsonPath("$.items[0].exchange.eligible").value(false));
        customer.post("/api/account/orders/" + replacement + "/exchanges", body(item, "XS", 1, "still wrong")).andExpect(status().isConflict());
    }

    @Test
    void rateLimited() throws Exception {
        for (int i = 0; i < 5; i++) {
            customer.post(url(), body(itemId, "M", 1, "same size")).andExpect(status().isBadRequest());
        }
        customer.post(url(), body(itemId, "L", 1, "too tight")).andExpect(status().isTooManyRequests());
    }
}
