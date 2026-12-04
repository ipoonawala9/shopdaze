package com.daze.recommendation;

import com.daze.recommendation.Interactions.Triple;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The nightly learning run: refresh content scores, recount "customers also bought", then check whether a model learned
 * from behaviour beats the content model on held-out data. It replaces the learned scores only when it does and enough
 * shoppers have enough history; otherwise yesterday's stay. Every run is logged in {@code model_runs}.
 */
@Component
public class TrainingJob {

    private static final Logger log = LoggerFactory.getLogger(TrainingJob.class);

    public enum Status { PUBLISHED, KEPT, FAILED, SKIPPED }

    public record RunResult(Status status, Long runId) {}

    static final int MIN_ELIGIBLE_ACTORS = 200;
    static final int MAX_ACTORS = 20_000, MAX_INTERACTIONS = 200_000;
    static final int K = 4;
    static final Duration EVENT_RETENTION = Duration.ofDays(180);
    static final Duration BASKET_WINDOW = Duration.ofDays(365);
    static final int MIN_SUPPORT = 2;

    private final Interactions interactions;
    private final RecommendationStore store;
    private final RecommendationIndex index;
    private final JdbcClient jdbc;
    private final Clock clock;
    private final ReentrantLock running = new ReentrantLock();

    TrainingJob(Interactions interactions, RecommendationStore store, RecommendationIndex index, JdbcClient jdbc, Clock clock) {
        this.interactions = interactions;
        this.store = store;
        this.index = index;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** 03:15 in India, when the shop is quiet. */
    @Scheduled(cron = "0 15 3 * * *", zone = "Asia/Kolkata")
    void nightly() {
        RunResult r = run(false);
        log.info("recommendation training: {}", r.status());
    }

    /** {@code force} runs even when nothing changed since the last run (the console's "run now"). */
    public RunResult run(boolean force) {
        if (!running.tryLock()) {
            return new RunResult(Status.SKIPPED, null);
        }
        try {
            purgeOldEvents();
            String mark = inputMark();
            if (!force && mark.equals(lastMark())) {
                return new RunResult(Status.SKIPPED, insertRun("SKIPPED", mark, "nothing changed since the last run"));
            }
            long runId = insertRun("RUNNING", mark, null);
            try {
                return new RunResult(train(runId), runId);
            } catch (RuntimeException e) {
                log.warn("recommendation training failed; keeping the previous scores", e);
                jdbc.sql("update model_runs set status = 'FAILED', finished_at = :now, note = :note where id = :id")
                        .param("now", Timestamp.from(clock.instant())).param("note", e.getClass().getSimpleName())
                        .param("id", runId).update();
                return new RunResult(Status.FAILED, runId);
            }
        } finally {
            running.unlock();
        }
    }

    private Status train(long runId) {
        index.rebuildContentNow();

        var baskets = interactions.baskets(clock.instant().minus(BASKET_WINDOW));
        Map<UUID, List<Scored>> alsoBought = CoOccurrence.jaccard(baskets, MIN_SUPPORT, RecommendationIndex.TOP_K);

        List<Triple> triples = interactions.triples(MAX_ACTORS, MAX_INTERACTIONS);
        Evaluation.Split split = Evaluation.leaveLatestOut(triples);
        int eligible = split.heldOut().size();
        Map<UUID, double[]> content = contentVectors();
        List<UUID> candidates = new ArrayList<>(content.keySet());

        Evaluation.Metrics baseline = Evaluation.precisionRecall(
                Evaluation.contentRanking(split.train(), content, candidates), split.heldOut(), K);
        Evaluation.Metrics learned = eligible == 0 ? new Evaluation.Metrics(0, 0) : Evaluation.precisionRecall(
                Evaluation.learnedRanking(split.train(), Als.train(split.train(), Als.Params.DEFAULTS), candidates),
                split.heldOut(), K);

        boolean publish = eligible >= MIN_ELIGIBLE_ACTORS && learned.precision() > baseline.precision();
        Map<String, Map<UUID, List<Scored>>> similarities = new HashMap<>();
        Map<String, Map<UUID, double[]>> embeddings = new HashMap<>();
        similarities.put("ALSO_BOUGHT", alsoBought);
        if (publish) {
            Map<UUID, double[]> items = Als.train(triples, Als.Params.DEFAULTS).itemEmbeddings();
            items.keySet().retainAll(content.keySet()); // ACTIVE pieces only
            similarities.put("LEARNED", ContentModel.similar(items, RecommendationIndex.TOP_K));
            embeddings.put("LEARNED", items);
        }
        store.publish(similarities, embeddings);

        Status status = publish ? Status.PUBLISHED : Status.KEPT;
        jdbc.sql("""
                        update model_runs set status = :status, finished_at = :now, actors = :actors, eligible_actors = :eligible,
                            interactions = :interactions, baskets = :baskets,
                            precision_learned = :pl, recall_learned = :rl, precision_baseline = :pb, recall_baseline = :rb,
                            note = :note
                        where id = :id""")
                .param("status", status.name()).param("now", Timestamp.from(clock.instant()))
                .param("actors", (int) triples.stream().map(Triple::actor).distinct().count())
                .param("eligible", eligible).param("interactions", triples.size()).param("baskets", baskets.size())
                .param("pl", learned.precision()).param("rl", learned.recall())
                .param("pb", baseline.precision()).param("rb", baseline.recall())
                .param("note", publish ? null : keptReason(eligible, learned, baseline))
                .param("id", runId).update();
        return status;
    }

    private static String keptReason(int eligible, Evaluation.Metrics learned, Evaluation.Metrics baseline) {
        if (eligible < MIN_ELIGIBLE_ACTORS) {
            return "needs " + MIN_ELIGIBLE_ACTORS + " shoppers with 3+ pieces; has " + eligible;
        }
        return learned.precision() > baseline.precision() ? null : "learned model didn't beat the content model";
    }

    private Map<UUID, double[]> contentVectors() {
        Map<UUID, double[]> out = new LinkedHashMap<>();
        jdbc.sql("select e.product_id, e.vector from product_embeddings e join products p on p.id = e.product_id and p.status = 'ACTIVE' where e.space = 'CONTENT'")
                .query(rs -> {
                    Float[] v = (Float[]) rs.getArray("vector").getArray();
                    double[] d = new double[v.length];
                    for (int i = 0; i < v.length; i++) {
                        d[i] = v[i];
                    }
                    out.put(rs.getObject("product_id", UUID.class), d);
                });
        return out;
    }

    private void purgeOldEvents() {
        jdbc.sql("delete from events where created_at < :cutoff")
                .param("cutoff", Timestamp.from(clock.instant().minus(EVENT_RETENTION))).update();
    }

    /** Changes whenever something the run reads changes: events, orders or products. */
    private String inputMark() {
        return jdbc.sql("""
                        select concat_ws('|',
                            (select coalesce(max(id), 0) from events),
                            (select count(*) from events),
                            (select max(updated_at) from orders),
                            (select max(updated_at) from products),
                            (select count(*) from products where status = 'ACTIVE'))""")
                .query(String.class).single();
    }

    private String lastMark() {
        return jdbc.sql("""
                        select input_mark from model_runs where status in ('PUBLISHED', 'KEPT')
                        order by started_at desc, id desc limit 1""")
                .query(String.class).optional().orElse(null);
    }

    private long insertRun(String status, String mark, String note) {
        Instant now = clock.instant();
        return jdbc.sql("""
                        insert into model_runs (started_at, finished_at, status, input_mark, note)
                        values (:now, :finished, :status, :mark, :note) returning id""")
                .param("now", Timestamp.from(now)).param("finished", "RUNNING".equals(status) ? null : Timestamp.from(now), java.sql.Types.TIMESTAMP)
                .param("status", status).param("mark", mark).param("note", note, java.sql.Types.VARCHAR)
                .query(Long.class).single();
    }
}
