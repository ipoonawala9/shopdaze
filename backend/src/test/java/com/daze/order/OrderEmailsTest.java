package com.daze.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.daze.ApiTestSupport;
import com.daze.email.EmailMessage;
import com.daze.email.LoggingEmailSender;
import com.daze.support.Checkouts;
import com.daze.support.Fixtures;
import com.daze.support.TestClient;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class OrderEmailsTest extends ApiTestSupport {

    @Autowired OrderEmails orderEmails;
    @Autowired LoggingEmailSender emails;

    @AfterEach
    void reset() {
        Fixtures.resetInventory(jdbc);
    }

    private UUID orderId(String number) {
        return jdbc.sql("select id from orders where number = ?").param(number).query(UUID.class).single();
    }

    @Test
    void confirmationHasItemsTotalsAndPackagingName() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "avocado-set", "M", 2);
        orderEmails.sendConfirmed(orderId(placed.number()));
        EmailMessage m = emails.latestTo(Checkouts.email(c, json)).orElseThrow();
        assertThat(m.subject()).isEqualTo("your dazé order " + placed.number() + " is confirmed ✿");
        assertThat(m.html()).contains(placed.number(), "Avocado Set", "size M", "₹2,647", "₹2,548", "₹99", "“Riya”",
                "http://localhost:3000/orders/" + placed.number(), "Mumbai", "7–15 business days");
        assertThat(m.text()).contains(placed.number(), "₹2,647");
    }

    @Test
    void refundEmailHasAmountAndReason() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "lemonade-set", "S", 1);
        orderEmails.sendRefunded(orderId(placed.number()), "the size sold out before your payment completed");
        EmailMessage m = emails.latestTo(Checkouts.email(c, json)).orElseThrow();
        assertThat(m.subject()).isEqualTo("we've refunded your dazé order " + placed.number());
        assertThat(m.html()).contains("₹1,373", "the size sold out before your payment completed", "5–7 business days", "hey.shopdaze@gmail.com");
    }

    @Test
    void shippedEmailHasWaybillAndLink() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "avocado-set", "S", 1);
        orderEmails.sendShipped(orderId(placed.number()), "1234567890123");
        EmailMessage m = emails.latestTo(Checkouts.email(c, json)).orElseThrow();
        assertThat(m.subject()).isEqualTo("your dazé order " + placed.number() + " is on its way ✿");
        assertThat(m.html()).contains("1234567890123", "http://localhost:3000/orders/" + placed.number());
        assertThat(m.text()).contains("1234567890123");
    }

    @Test
    void deliveredEmailOffersExchangeUntilDeadline() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "avocado-set", "S", 1);
        orderEmails.sendDelivered(orderId(placed.number()), java.time.Instant.parse("2026-12-03T13:10:00Z"));
        EmailMessage m = emails.latestTo(Checkouts.email(c, json)).orElseThrow();
        assertThat(m.subject()).isEqualTo("your dazé order " + placed.number() + " has arrived ✿");
        assertThat(m.html()).contains("wrong size?", "3 dec, 6:40 pm");
        orderEmails.sendDelivered(orderId(placed.number()), null);
        assertThat(emails.latestTo(Checkouts.email(c, json)).orElseThrow().html()).doesNotContain("wrong size?");
    }

    @Test
    void htmlEscapesUserText() throws Exception {
        TestClient c = verified();
        var placed = Checkouts.place(c, json, "cherry-berry-top", "L", 1, "<b>x</b>");
        orderEmails.sendConfirmed(orderId(placed.number()));
        EmailMessage m = emails.latestTo(Checkouts.email(c, json)).orElseThrow();
        assertThat(m.html()).contains("&lt;b&gt;x&lt;/b&gt;").doesNotContain("<b>x</b>");
    }
}
