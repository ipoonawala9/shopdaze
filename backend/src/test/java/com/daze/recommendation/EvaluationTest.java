package com.daze.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.daze.recommendation.Interactions.Triple;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EvaluationTest {

    static final UUID P1 = UUID.randomUUID(), P2 = UUID.randomUUID(), P3 = UUID.randomUUID(), P4 = UUID.randomUUID();
    static final Instant T = Instant.parse("2026-11-01T00:00:00Z");

    @Test
    void holdsOutTheLatest() {
        List<Triple> data = List.of(
                new Triple("u:1", P1, 1, T), new Triple("u:1", P2, 3, T.plusSeconds(5)), new Triple("u:1", P3, 1, T.plusSeconds(2)),
                new Triple("a:2", P1, 1, T), new Triple("a:2", P2, 1, T.plusSeconds(1))); // only 2 pieces: not evaluated
        Evaluation.Split split = Evaluation.leaveLatestOut(data);
        assertThat(split.heldOut()).isEqualTo(Map.of("u:1", P2));
        assertThat(split.train()).hasSize(4).noneMatch(t -> t.actor().equals("u:1") && t.productId().equals(P2));
    }

    @Test
    void precisionOfKnownRanking() {
        Map<String, List<UUID>> ranked = Map.of(
                "u:1", List.of(P1, P2, P3, P4),   // hit
                "u:2", List.of(P3, P4, P1, P2),   // hit at 4
                "u:3", List.of(P1, P2, P3, P4));  // miss
        Map<String, UUID> heldOut = Map.of("u:1", P2, "u:2", P2, "u:3", UUID.randomUUID());
        Evaluation.Metrics m = Evaluation.precisionRecall(ranked, heldOut, 4);
        assertThat(m.precision()).isCloseTo(2.0 / 12, within(1e-12));
        assertThat(m.recall()).isCloseTo(2.0 / 3, within(1e-12));
        assertThat(Evaluation.precisionRecall(Map.of(), Map.of(), 4)).isEqualTo(new Evaluation.Metrics(0, 0));
    }

    @Test
    void rankersSkipWhatTheActorSaw() {
        List<Triple> train = List.of(new Triple("u:1", P1, 1, T));
        Map<UUID, double[]> content = Map.of(P1, new double[] {1, 0}, P2, new double[] {1, 0}, P3, new double[] {0, 1});
        List<UUID> ranked = Evaluation.contentRanking(train, content, List.of(P1, P2, P3)).get("u:1");
        assertThat(ranked).containsExactly(P2, P3);
    }
}
