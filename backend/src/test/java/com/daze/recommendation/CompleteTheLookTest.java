package com.daze.recommendation;

import static com.daze.recommendation.ContentModelTest.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CompleteTheLookTest {

    @Test
    void topsPairWithBottoms() {
        List<ProductFeatures> seed = seed();
        Map<UUID, List<Scored>> looks = CompleteTheLook.compute(seed, ContentModel.vectors(seed), 6);
        assertThat(looks.get(CHERRY)).extracting(Scored::id).containsExactly(PINA);
        assertThat(looks.get(PINA)).extracting(Scored::id).containsExactly(CHERRY);
    }

    @Test
    void setsAndDressesGetNone() {
        List<ProductFeatures> seed = seed();
        Map<UUID, List<Scored>> looks = CompleteTheLook.compute(seed, ContentModel.vectors(seed), 6);
        assertThat(looks.getOrDefault(AVOCADO, List.of())).isEmpty();
        assertThat(looks.getOrDefault(VANILLA, List.of())).isEmpty();
        assertThat(looks.values().stream().flatMap(List::stream).map(Scored::id)).doesNotContain(AVOCADO, LEMONADE, VANILLA, ROSIE);
    }

    @Test
    void sharedColourBeatsClash() {
        UUID top = UUID.randomUUID(), sameColour = UUID.randomUUID(), neutral = UUID.randomUUID(), clash = UUID.randomUUID();
        List<ProductFeatures> items = List.of(
                new ProductFeatures(top, "tops", List.of("yellow"), List.of("solid"), "MID", List.of()),
                new ProductFeatures(clash, "bottoms", List.of("purple"), List.of("solid"), "MID", List.of()),
                new ProductFeatures(neutral, "bottoms", List.of("denim"), List.of("solid"), "MID", List.of()),
                new ProductFeatures(sameColour, "bottoms", List.of("yellow"), List.of("solid"), "MID", List.of()));
        assertThat(CompleteTheLook.compute(items, ContentModel.vectors(items), 6).get(top))
                .extracting(Scored::id).containsExactly(sameColour, neutral, clash);
        assertThat(CompleteTheLook.harmony(items.get(0), items.get(3))).isEqualTo(1.0);
        assertThat(CompleteTheLook.harmony(items.get(0), items.get(2))).isEqualTo(0.8);
        assertThat(CompleteTheLook.harmony(items.get(0), items.get(1))).isEqualTo(0.5);
    }
}
