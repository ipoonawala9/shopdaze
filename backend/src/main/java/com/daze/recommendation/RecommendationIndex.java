package com.daze.recommendation;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Keeps the content-based scores current. Product writes request a rebuild; requests within the debounce window share
 * one rebuild, and rebuilds never overlap.
 */
@Component
public class RecommendationIndex {

    private static final Logger log = LoggerFactory.getLogger(RecommendationIndex.class);
    static final int TOP_K = 12;
    static final int COMPLEMENTS_K = 6;

    private final RecommendationStore store;
    private final JdbcClient jdbc;
    private final Duration debounce;
    private final AtomicBoolean pending = new AtomicBoolean();
    private final ReentrantLock building = new ReentrantLock();

    RecommendationIndex(RecommendationStore store, JdbcClient jdbc,
            @Value("${daze.recommendations.rebuild-debounce:5s}") Duration debounce) {
        this.store = store;
        this.jdbc = jdbc;
        this.debounce = debounce;
    }

    /** After a product write commits: rebuild soon, in the background. */
    public void requestContentRebuild() {
        if (!pending.compareAndSet(false, true)) {
            return; // the pending rebuild will see this write too
        }
        Thread.ofVirtual().name("recommendations-content").start(() -> {
            try {
                Thread.sleep(debounce);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            pending.set(false); // a write from here on schedules another rebuild
            try {
                rebuildContentNow();
            } catch (RuntimeException e) {
                log.warn("content recommendations rebuild failed; keeping the previous scores", e);
            }
        });
    }

    /** First start (or a fresh database): build the content scores so the rows aren't empty until tonight. */
    @EventListener(ApplicationReadyEvent.class)
    void buildIfEmpty() {
        if (jdbc.sql("select not exists (select 1 from product_embeddings where space = 'CONTENT')").query(Boolean.class).single()) {
            requestContentRebuild();
        }
    }

    /** Rebuilds content similarity, complete-the-look and content embeddings for ACTIVE products, now, on this thread. */
    public void rebuildContentNow() {
        building.lock();
        try {
            var features = store.activeFeatures();
            var vectors = ContentModel.vectors(features);
            store.publish(Map.of(
                            "SIMILAR", ContentModel.similar(vectors, TOP_K),
                            "COMPLEMENT", CompleteTheLook.compute(features, vectors, COMPLEMENTS_K)),
                    Map.of("CONTENT", vectors));
        } finally {
            building.unlock();
        }
    }
}
