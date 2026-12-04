package com.daze.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import com.daze.ApiTestSupport;
import com.daze.support.Fixtures;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Inputs are dated in the future so rows other tests leave behind don't count. */
class InteractionsTest extends ApiTestSupport {

    @Autowired Interactions interactions;

    static final Instant FUTURE = Instant.parse("2031-03-01T00:00:00Z");

    @org.junit.jupiter.api.AfterEach
    void forgetFutureRows() {
        Timestamp future = Timestamp.from(FUTURE);
        jdbc.sql("delete from events where created_at >= ?").param(future).update();
        jdbc.sql("delete from order_items where order_id in (select id from orders where paid_at >= ?)").param(future).update();
        jdbc.sql("delete from orders where paid_at >= ?").param(future).update();
    }

    private UUID id(String slug) {
        return jdbc.sql("select id from products where slug = ?").param(slug).query(UUID.class).single();
    }

    private void event(UUID user, UUID anon, String type, String slug, Instant at) {
        jdbc.sql("insert into events (user_id, anon_id, type, product_id, created_at) values (?, ?, ?, ?, ?)")
                .params(user, anon, type, id(slug), Timestamp.from(at)).update();
    }

    private UUID paidOrder(UUID user, Instant paidAt, String... slugs) {
        UUID order = Fixtures.pendingOrder(jdbc, user);
        for (String slug : slugs) {
            Fixtures.addItem(jdbc, order, slug, "M", 1);
        }
        jdbc.sql("update orders set status = 'PAID', paid_at = ? where id = ?").params(Timestamp.from(paidAt), order).update();
        return order;
    }

    @Test
    void basketsFromPaidOrdersAndCartDays() {
        Instant since = FUTURE.plusSeconds(86_400 * 10);
        UUID user = Fixtures.newUser(jdbc);
        paidOrder(user, since.plusSeconds(60), "cherry-berry-top", "pina-colada-pants");
        paidOrder(user, since.plusSeconds(120), "avocado-set"); // one piece: no basket
        UUID pending = Fixtures.pendingOrder(jdbc, user);
        Fixtures.addItem(jdbc, pending, "lemonade-set", "M", 1);
        Fixtures.addItem(jdbc, pending, "avocado-set", "M", 1);
        UUID shopper = Fixtures.newUser(jdbc);
        event(shopper, null, "ADD_TO_CART", "lemonade-set", since.plusSeconds(3_600));
        event(shopper, null, "ADD_TO_CART", "rosie-sip-mini-dress", since.plusSeconds(7_200));
        event(shopper, null, "VIEW", "vanilla-latte-mini-dress", since.plusSeconds(7_300)); // views aren't baskets

        assertThat(interactions.baskets(since)).containsExactlyInAnyOrder(
                Set.of(id("cherry-berry-top"), id("pina-colada-pants")),
                Set.of(id("lemonade-set"), id("rosie-sip-mini-dress")));
    }

    @Test
    void anonymousBagAddsMakeNoBaskets() {
        // anyone can mint a fresh browser id, so only signed-in shoppers' bag adds can shape "customers also bought"
        Instant since = FUTURE.plusSeconds(86_400 * 40);
        UUID anon = UUID.randomUUID();
        event(null, anon, "ADD_TO_CART", "lemonade-set", since.plusSeconds(60));
        event(null, anon, "ADD_TO_CART", "avocado-set", since.plusSeconds(120));
        assertThat(interactions.baskets(since)).isEmpty();
    }

    @Test
    void cartDaysUseIndianDates() {
        Instant since = FUTURE.plusSeconds(86_400 * 20);
        UUID anon = Fixtures.newUser(jdbc), other = Fixtures.newUser(jdbc);
        Instant day = since.plusSeconds(86_400);
        // 18:00 and 19:00 UTC are 23:30 and 00:30 in India: two different days
        event(anon, null, "ADD_TO_CART", "lemonade-set", day.plusSeconds(18 * 3600));
        event(anon, null, "ADD_TO_CART", "avocado-set", day.plusSeconds(19 * 3600));
        // 19:00 UTC and the next 10:00 UTC are the same Indian day
        event(other, null, "ADD_TO_CART", "lemonade-set", day.plusSeconds(19 * 3600));
        event(other, null, "ADD_TO_CART", "avocado-set", day.plusSeconds(34 * 3600));
        assertThat(interactions.baskets(since)).containsExactly(Set.of(id("lemonade-set"), id("avocado-set")));
    }

    @Test
    void inactiveProductsLeftOut() {
        Instant since = FUTURE.plusSeconds(86_400 * 30);
        String slug = "gone-" + UUID.randomUUID().toString().substring(0, 8);
        UUID archived = jdbc.sql("""
                insert into products (slug, name, category_id, mrp_paise, sale_price_paise, status)
                select :slug, 'gone', category_id, 90000, 90000, 'ACTIVE' from products where slug = 'cherry-berry-top' returning id""")
                .param("slug", slug).query(UUID.class).single();
        try {
            UUID shopper = Fixtures.newUser(jdbc);
            event(shopper, null, "ADD_TO_CART", slug, since.plusSeconds(60));
            event(shopper, null, "ADD_TO_CART", "cherry-berry-top", since.plusSeconds(120));
            event(shopper, null, "ADD_TO_CART", "pina-colada-pants", since.plusSeconds(180));
            jdbc.sql("update products set status = 'ARCHIVED' where id = ?").param(archived).update();
            assertThat(interactions.baskets(since)).containsExactly(Set.of(id("cherry-berry-top"), id("pina-colada-pants")));
            assertThat(interactions.triples(100_000, 1_000_000)).noneMatch(t -> t.productId().equals(archived));
        } finally {
            jdbc.sql("delete from products where id = ?").param(archived).update();
        }
    }

    @Test
    void purchasesWeighFive() {
        Instant at = FUTURE.plusSeconds(86_400 * 40);
        UUID user = Fixtures.newUser(jdbc);
        UUID anon = UUID.randomUUID();
        event(user, anon, "VIEW", "cherry-berry-top", at);
        event(user, anon, "ADD_TO_CART", "cherry-berry-top", at.plusSeconds(60));
        paidOrder(user, at.plusSeconds(120), "cherry-berry-top");
        event(null, anon, "VIEW", "lemonade-set", at.plusSeconds(10)); // before sign-in: the browser is its own actor

        List<Interactions.Triple> mine = interactions.triples(100_000, 1_000_000).stream()
                .filter(t -> t.actor().equals("u:" + user) || t.actor().equals("a:" + anon)).toList();
        assertThat(mine).extracting(Interactions.Triple::actor, t -> t.productId(), Interactions.Triple::weight)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple("u:" + user, id("cherry-berry-top"), 9.0),
                        org.assertj.core.groups.Tuple.tuple("a:" + anon, id("lemonade-set"), 1.0));
        assertThat(mine.stream().filter(t -> t.actor().startsWith("u:")).findFirst().orElseThrow().lastAt())
                .isEqualTo(at.plusSeconds(120));
    }

    @Test
    void mostRecentActorsFirst() {
        Instant at = FUTURE.plusSeconds(86_400 * 400); // later than anything else in the suite
        UUID older = UUID.randomUUID(), newer = UUID.randomUUID();
        event(null, older, "VIEW", "avocado-set", at);
        event(null, older, "VIEW", "lemonade-set", at.plusSeconds(1));
        event(null, newer, "VIEW", "avocado-set", at.plusSeconds(100));
        List<Interactions.Triple> top = interactions.triples(1, 1_000_000);
        assertThat(top).extracting(Interactions.Triple::actor).containsOnly("a:" + newer);
        assertThat(interactions.triples(2, 2)).hasSize(2).extracting(Interactions.Triple::actor).first().isEqualTo("a:" + newer);
    }
}
