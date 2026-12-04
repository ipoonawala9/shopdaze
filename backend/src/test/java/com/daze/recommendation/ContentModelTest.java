package com.daze.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ContentModelTest {

    static final UUID AVOCADO = UUID.randomUUID(), LEMONADE = UUID.randomUUID(), CHERRY = UUID.randomUUID(),
            PINA = UUID.randomUUID(), VANILLA = UUID.randomUUID(), ROSIE = UUID.randomUUID();

    /** The six launch pieces, as seeded. */
    static List<ProductFeatures> seed() {
        return List.of(
                features(AVOCADO, "sets", List.of("green", "white"), List.of("stripe", "print"), 127400, "avocado set", "green set",
                        "A playful striped co-ord set made for days when you want to keep things fun and effortless."),
                features(LEMONADE, "sets", List.of("yellow", "white"), List.of("stripe"), 127400, "lemonade set", "yellow set",
                        "A cheerful yellow striped co-ord set that brings a little sunshine to your wardrobe."),
                features(CHERRY, "tops", List.of("red", "white"), List.of("check", "print", "tie-back"), 89900, "cherry berry top", "red top",
                        "A playful statement checkered top featuring a fun print and a charming tie-back detail."),
                features(PINA, "bottoms", List.of("white"), List.of("solid"), 97400, "pina colada pants", "white pants",
                        "Your go-to white pants for effortless everyday styling. Easy to pair with your favourite tops."),
                features(VANILLA, "dresses", List.of("white"), List.of("solid"), 112400, "vanilla latte mini dress", "white dress",
                        "A timeless white mini dress with a playful yet feminine feel."),
                features(ROSIE, "dresses", List.of("peach", "pink", "multi"), List.of("stripe"), 112400, "rosie sip mini dress", "peach striped dress",
                        "A pretty multi-coloured striped mini dress that brings together playful charm and effortless style."));
    }

    static ProductFeatures features(UUID id, String category, List<String> colours, List<String> patterns, long price,
            String name, String nickname, String description) {
        return new ProductFeatures(id, category, colours, patterns, ProductFeatures.priceBand(price),
                ProductFeatures.words(name + " " + nickname + " " + description));
    }

    @Test
    void sameCategoryAndColourIsNearest() {
        Map<UUID, List<Scored>> similar = ContentModel.similar(ContentModel.vectors(seed()), 12);
        assertThat(similar.get(LEMONADE).getFirst().id()).isEqualTo(AVOCADO);
        assertThat(similar.get(VANILLA).getFirst().id()).isEqualTo(ROSIE);
        assertThat(similar.get(LEMONADE)).extracting(Scored::id).doesNotContain(LEMONADE);
        List<Double> scores = similar.get(LEMONADE).stream().map(Scored::score).toList();
        assertThat(scores).isSortedAccordingTo((a, b) -> Double.compare(b, a)).allSatisfy(s -> assertThat(s).isBetween(0.0, 1.0 + 1e-9));
    }

    @Test
    void descriptionWordsCount() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
        List<ProductFeatures> items = List.of(
                new ProductFeatures(a, "tops", List.of(), List.of(), "MID", ProductFeatures.words("linen beach holiday")),
                new ProductFeatures(b, "tops", List.of(), List.of(), "MID", ProductFeatures.words("linen beach sunset")),
                new ProductFeatures(c, "tops", List.of(), List.of(), "MID", ProductFeatures.words("velvet party winter")));
        Map<UUID, List<Scored>> similar = ContentModel.similar(ContentModel.vectors(items), 12);
        assertThat(similar.get(a).getFirst().id()).isEqualTo(b);
        assertThat(similar.get(a).getFirst().score()).isGreaterThan(similar.get(a).get(1).score());
    }

    @Test
    void stopwordsIgnored() {
        assertThat(ProductFeatures.words("The perfect top for a day AND it's made with love, 100% cotton!"))
                .containsExactly("perfect", "top", "day", "made", "love", "cotton");
    }

    @Test
    void priceBands() {
        assertThat(ProductFeatures.priceBand(99_900)).isEqualTo("LOW");
        assertThat(ProductFeatures.priceBand(100_000)).isEqualTo("MID");
        assertThat(ProductFeatures.priceBand(200_000)).isEqualTo("MID");
        assertThat(ProductFeatures.priceBand(200_100)).isEqualTo("HIGH");
    }

    @Test
    void emptyAndSingleProductCatalogues() {
        assertThat(ContentModel.similar(ContentModel.vectors(List.of()), 12)).isEmpty();
        UUID only = UUID.randomUUID();
        Map<UUID, double[]> one = ContentModel.vectors(List.of(new ProductFeatures(only, "sets", List.of(), List.of(), "LOW", List.of())));
        assertThat(one).containsKey(only);
        assertThat(ContentModel.similar(one, 12).getOrDefault(only, List.of())).isEmpty();
    }

    @Test
    void noDescriptionStillHasAVector() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        Map<UUID, double[]> v = ContentModel.vectors(List.of(
                new ProductFeatures(a, "sets", List.of("white"), List.of(), "MID", List.of()),
                new ProductFeatures(b, "sets", List.of("white"), List.of("solid"), "MID", ProductFeatures.words("easy linen set"))));
        assertThat(Vectors.norm(v.get(a))).isCloseTo(1.0, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(ContentModel.similar(v, 12).get(a)).extracting(Scored::id).containsExactly(b);
    }
}
