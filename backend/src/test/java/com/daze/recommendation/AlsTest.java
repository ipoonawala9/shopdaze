package com.daze.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.daze.recommendation.Interactions.Triple;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class AlsTest {

    /** Two groups of actors who like disjoint sets of products; each actor has seen 3 of their group's 6. */
    static List<Triple> plantedTaste(List<UUID> groupA, List<UUID> groupB, int actorsPerGroup, long seed) {
        Random rnd = new Random(seed);
        List<Triple> out = new ArrayList<>();
        Instant t = Instant.parse("2026-11-01T00:00:00Z");
        for (int g = 0; g < 2; g++) {
            List<UUID> pool = g == 0 ? groupA : groupB;
            for (int a = 0; a < actorsPerGroup; a++) {
                List<UUID> shuffled = new ArrayList<>(pool);
                java.util.Collections.shuffle(shuffled, rnd);
                for (int i = 0; i < 3; i++) {
                    out.add(new Triple("a:" + g + "-" + a, shuffled.get(i), 1 + rnd.nextInt(3), t.plusSeconds(a * 10L + i)));
                }
            }
        }
        return out;
    }

    static List<UUID> ids(int n) {
        return IntStream.range(0, n).mapToObj(i -> UUID.randomUUID()).toList();
    }

    @Test
    void recoversPlantedTaste() {
        List<UUID> a = ids(6), b = ids(6);
        Als.Model model = Als.train(plantedTaste(a, b, 40, 7), Als.Params.DEFAULTS);
        for (String actor : List.of("a:0-3", "a:0-17", "a:1-5", "a:1-30")) {
            List<UUID> group = actor.startsWith("a:0") ? a : b;
            double[] u = model.userVector(actor);
            List<UUID> top3 = model.itemIds().stream()
                    .sorted(Comparator.comparingDouble((UUID i) -> -Vectors.dot(u, model.itemVector(i))))
                    .limit(3).toList();
            assertThat(group).containsAll(top3);
        }
        // compared through the shoppers, pieces from the same group are closer to each other than to the other group
        var e = model.itemEmbeddings();
        for (UUID x : a.subList(1, 6)) {
            for (UUID y : b) {
                assertThat(Vectors.cosine(e.get(a.get(0)), e.get(x))).isGreaterThan(Vectors.cosine(e.get(a.get(0)), e.get(y)));
            }
        }
    }

    @Test
    void choleskySolvesKnownSystem() {
        double[][] m = {{4, 12, -16}, {12, 37, -43}, {-16, -43, 98}};
        double[] x = Als.solve(m, new double[] {1, 2, 3});
        // check A·x = b
        for (int r = 0; r < 3; r++) {
            assertThat(m[r][0] * x[0] + m[r][1] * x[1] + m[r][2] * x[2]).isCloseTo(new double[] {1, 2, 3}[r], within(1e-9));
        }
    }

    @Test
    void deterministicWithSeed() {
        List<UUID> a = ids(6), b = ids(6);
        List<Triple> data = plantedTaste(a, b, 20, 3);
        Als.Model one = Als.train(data, Als.Params.DEFAULTS);
        Als.Model two = Als.train(data, Als.Params.DEFAULTS);
        assertThat(one.itemVector(a.get(0))).containsExactly(two.itemVector(a.get(0)));
    }

    @Test
    void emptyInputGivesEmptyModel() {
        Als.Model model = Als.train(List.of(), Als.Params.DEFAULTS);
        assertThat(model.itemIds()).isEmpty();
    }
}
