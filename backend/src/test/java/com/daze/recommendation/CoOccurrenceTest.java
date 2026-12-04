package com.daze.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CoOccurrenceTest {

    static final UUID A = UUID.randomUUID(), B = UUID.randomUUID(), C = UUID.randomUUID(), D = UUID.randomUUID();

    @Test
    void jaccardOfKnownBaskets() {
        // A in 4 baskets, B in 3, C in 2; A&B together 3 times, A&C twice, B&C once
        List<Set<UUID>> baskets = List.of(Set.of(A, B), Set.of(A, B, C), Set.of(A, B), Set.of(A, C), Set.of(D));
        Map<UUID, List<Scored>> out = CoOccurrence.jaccard(baskets, 2, 12);
        // A~B: 3 / (4 + 3 - 3) = 0.75; A~C: 2 / (4 + 2 - 2) = 0.5
        assertThat(out.get(A)).extracting(Scored::id).containsExactly(B, C);
        assertThat(out.get(A).get(0).score()).isCloseTo(0.75, within(1e-9));
        assertThat(out.get(A).get(1).score()).isCloseTo(0.5, within(1e-9));
        assertThat(out.get(C)).extracting(Scored::id).containsExactly(A);
        assertThat(out.get(B)).extracting(Scored::id).containsExactly(A);
        assertThat(out).doesNotContainKey(D);
    }

    @Test
    void belowSupportDropped() {
        List<Set<UUID>> baskets = List.of(Set.of(A, B), Set.of(A, C), Set.of(A, C));
        Map<UUID, List<Scored>> out = CoOccurrence.jaccard(baskets, 2, 12);
        assertThat(out.get(A)).extracting(Scored::id).containsExactly(C);
        assertThat(out).doesNotContainKey(B);
        assertThat(CoOccurrence.jaccard(List.of(), 2, 12)).isEmpty();
    }

    @Test
    void keepsTopK() {
        List<Set<UUID>> baskets = List.of(Set.of(A, B, C, D), Set.of(A, B, C, D));
        assertThat(CoOccurrence.jaccard(baskets, 2, 2).get(A)).hasSize(2);
    }
}
