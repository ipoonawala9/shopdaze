package com.daze.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import com.daze.recommendation.Interactions.Triple;
import com.daze.support.AdminTestSupport;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class TrainingJobTest extends AdminTestSupport {

    @Autowired TrainingJob job;
    @Autowired RecommendationStore store;
    @Autowired RecommendationIndex index;
    @Autowired Interactions realInteractions;

    final List<UUID> created = new ArrayList<>();

    /** Interactions that answer with whatever the test hands it. */
    static final class Fake extends Interactions {
        Supplier<List<Triple>> triples = List::of;
        Supplier<List<Set<UUID>>> baskets = List::of;

        Fake() {
            super(null);
        }

        @Override
        public List<Triple> triples(int maxActors, int maxRows) {
            return triples.get();
        }

        @Override
        public List<Set<UUID>> baskets(Instant since) {
            return baskets.get();
        }
    }

    final Fake fake = new Fake();

    TrainingJob withFake() {
        return new TrainingJob(fake, store, index, jdbc, clock);
    }

    @BeforeEach
    void freshState() {
        clock.reset();
        jdbc.sql("delete from product_similarity where kind in ('LEARNED', 'ALSO_BOUGHT')").update();
        jdbc.sql("delete from product_embeddings where space = 'LEARNED'").update();
    }

    @AfterEach
    void cleanUp() {
        for (UUID id : created) {
            jdbc.sql("delete from products where id = ?").param(id).update();
        }
        jdbc.sql("delete from product_similarity where kind in ('LEARNED', 'ALSO_BOUGHT')").update();
        jdbc.sql("delete from product_embeddings where space = 'LEARNED'").update();
        index.rebuildContentNow();
    }

    private UUID id(String slug) {
        return jdbc.sql("select id from products where slug = ?").param(slug).query(UUID.class).single();
    }

    private UUID product(String category, String colour, String description) {
        String slug = "train-" + UUID.randomUUID().toString().substring(0, 8);
        UUID p = jdbc.sql("""
                insert into products (slug, name, description, colour_families, pattern_tags, category_id, mrp_paise, sale_price_paise, status)
                select :slug, 'piece', :d, array[cast(:c as text)], array['solid'], (select id from categories where slug = :cat), 150000, 150000, 'ACTIVE'
                returning id""").param("slug", slug).param("d", description).param("c", colour).param("cat", category)
                .query(UUID.class).single();
        created.add(p);
        return p;
    }

    private void sentinel() {
        store.publish(Map.of("LEARNED", Map.of(id("avocado-set"), List.of(new Scored(id("lemonade-set"), 0.42)))), Map.of());
    }

    private boolean sentinelSurvives() {
        return jdbc.sql("select count(*) from product_similarity where kind = 'LEARNED' and product_id = ? and similar_product_id = ? and score = 0.42")
                .params(id("avocado-set"), id("lemonade-set")).query(Long.class).single() == 1;
    }

    private Map<String, Object> run(long id) {
        return jdbc.sql("select * from model_runs where id = ?").param(id).query().singleRow();
    }

    @Test
    void notEnoughDataNeverPublishes() {
        List<UUID> a = new ArrayList<>(), b = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            a.add(product("tops", "white", "easy cotton piece"));
            b.add(product("bottoms", "white", "easy cotton piece"));
        }
        fake.triples = () -> AlsTest.plantedTaste(a, b, 50, 11); // 100 eligible actors: fewer than 200
        sentinel();
        TrainingJob.RunResult result = withFake().run(true);
        assertThat(result.status()).isEqualTo(TrainingJob.Status.KEPT);
        assertThat(run(result.runId())).containsEntry("status", "KEPT").containsEntry("eligible_actors", 100);
        assertThat(sentinelSurvives()).isTrue();
    }

    @Test
    void worseModelIsNotPublished() {
        // every shopper's latest piece is a new one nobody else had touched: the learned model can't know it,
        // while its description shares a word with each of the pieces they saw
        String[] words = {"alpha", "bravo", "charlie", "delta", "echo", "foxtrot"};
        List<UUID> pool = new ArrayList<>();
        for (String w : words) {
            pool.add(product("tops", "red", "cotton " + w));
        }
        UUID newcomer = product("tops", "red", "cotton " + String.join(" ", words));
        for (int i = 0; i < 4; i++) {
            product("dresses", "blue", "silk evening gown");
        }
        java.util.Random rnd = new java.util.Random(5);
        Instant t = Instant.parse("2026-11-01T00:00:00Z");
        List<Triple> data = new ArrayList<>();
        for (int actor = 0; actor < 220; actor++) {
            int x = rnd.nextInt(6), y = (x + 1 + rnd.nextInt(5)) % 6;
            data.add(new Triple("a:" + actor, pool.get(x), 1, t));
            data.add(new Triple("a:" + actor, pool.get(y), 1, t.plusSeconds(1)));
            data.add(new Triple("a:" + actor, newcomer, 1, t.plusSeconds(2)));
        }
        fake.triples = () -> data;
        sentinel();
        TrainingJob.RunResult result = withFake().run(true);
        Map<String, Object> row = run(result.runId());
        assertThat(result.status()).isEqualTo(TrainingJob.Status.KEPT);
        assertThat((Double) row.get("precision_baseline")).isGreaterThan((Double) row.get("precision_learned"));
        assertThat(sentinelSurvives()).isTrue();
    }

    @Test
    void publishesWhenBetterAndEnoughData() {
        List<UUID> a = new ArrayList<>(), b = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            a.add(product("tops", "white", "easy cotton piece"));
            b.add(product("tops", "white", "easy cotton piece"));
        }
        fake.triples = () -> AlsTest.plantedTaste(a, b, 125, 13);
        fake.baskets = () -> List.of(Set.of(a.get(0), a.get(1)), Set.of(a.get(0), a.get(1)));
        long started = System.nanoTime();
        TrainingJob.RunResult result = withFake().run(true);
        long millis = (System.nanoTime() - started) / 1_000_000;
        System.out.println("training run with 250 synthetic actors took " + millis + " ms");
        assertThat(millis).isLessThan(10_000);

        Map<String, Object> row = run(result.runId());
        assertThat(result.status()).isEqualTo(TrainingJob.Status.PUBLISHED);
        assertThat(row).containsEntry("eligible_actors", 250).containsEntry("baskets", 2);
        assertThat((Double) row.get("precision_learned")).isGreaterThan((Double) row.get("precision_baseline"));
        assertThat(row.get("finished_at")).isNotNull();
        List<UUID> learned = jdbc.sql("select similar_product_id from product_similarity where kind = 'LEARNED' and product_id = ? order by score desc")
                .param(a.get(0)).query(UUID.class).list();
        assertThat(learned.subList(0, 5)).containsExactlyInAnyOrderElementsOf(a.subList(1, 6));
        assertThat(jdbc.sql("select array_length(vector, 1) from product_embeddings where space = 'LEARNED' and product_id = ?")
                .param(a.get(0)).query(Integer.class).single()).isEqualTo(16);
        assertThat(jdbc.sql("select count(*) from product_similarity where kind = 'ALSO_BOUGHT' and product_id = ? and similar_product_id = ?")
                .params(a.get(0), a.get(1)).query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void failureKeepsPreviousScores() {
        sentinel();
        fake.triples = () -> {
            throw new IllegalStateException("database went away");
        };
        TrainingJob.RunResult result = withFake().run(true);
        assertThat(result.status()).isEqualTo(TrainingJob.Status.FAILED);
        assertThat(run(result.runId())).containsEntry("status", "FAILED");
        assertThat((String) run(result.runId()).get("note")).contains("IllegalStateException");
        assertThat(sentinelSurvives()).isTrue();
    }

    @Test
    void runsDoNotOverlap() throws Exception {
        CountDownLatch inside = new CountDownLatch(1), release = new CountDownLatch(1);
        fake.triples = () -> {
            inside.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return List.of();
        };
        TrainingJob slow = withFake();
        Thread first = Thread.ofVirtual().start(() -> slow.run(true));
        assertThat(inside.await(10, TimeUnit.SECONDS)).isTrue();
        assertThat(slow.run(true).status()).isEqualTo(TrainingJob.Status.SKIPPED);
        release.countDown();
        first.join(10_000);
        assertThat(first.isAlive()).isFalse();
    }

    @Test
    void skipsWhenNothingChanged() {
        assertThat(job.run(true).status()).isNotEqualTo(TrainingJob.Status.SKIPPED);
        TrainingJob.RunResult again = job.run(false);
        assertThat(again.status()).isEqualTo(TrainingJob.Status.SKIPPED);
        assertThat(run(again.runId())).containsEntry("status", "SKIPPED");

        jdbc.sql("insert into events (anon_id, type, product_id) values (?, 'VIEW', ?)").params(UUID.randomUUID(), id("avocado-set")).update();
        assertThat(job.run(false).status()).isNotEqualTo(TrainingJob.Status.SKIPPED);
    }

    @Test
    void purgesOldEvents() {
        UUID anon = UUID.randomUUID();
        Instant now = clock.instant();
        jdbc.sql("insert into events (anon_id, type, product_id, created_at) values (?, 'VIEW', ?, ?)")
                .params(anon, id("avocado-set"), Timestamp.from(now.minus(Duration.ofDays(181)))).update();
        jdbc.sql("insert into events (anon_id, type, product_id, created_at) values (?, 'VIEW', ?, ?)")
                .params(anon, id("lemonade-set"), Timestamp.from(now.minus(Duration.ofDays(179)))).update();
        job.run(false);
        assertThat(jdbc.sql("select product_id from events where anon_id = ?").param(anon).query(UUID.class).list())
                .containsExactly(id("lemonade-set"));
    }
}
