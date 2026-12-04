package com.daze.recommendation.dto;

import java.time.Instant;

/** One training run as the console shows it. Metrics are null for runs that skipped or failed before evaluating. */
public record ModelRunView(long id, Instant startedAt, Instant finishedAt, String status, Integer actors, Integer eligibleActors,
        Integer interactions, Integer baskets, Double precisionLearned, Double recallLearned, Double precisionBaseline,
        Double recallBaseline, String note) {}
