package com.daze.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.daze.ApiTestSupport;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SeedImagesTest extends ApiTestSupport {

    @Test
    void everyActiveProductHasTwoImages() {
        List<Map<String, Object>> rows = jdbc.sql("""
                select p.slug, count(i.id) as n, min(i.sort_order) as first
                from products p left join product_images i on i.product_id = p.id
                where p.status = 'ACTIVE' group by p.slug""").query().listOfRows();
        assertThat(rows).hasSize(6);
        for (Map<String, Object> r : rows) {
            assertThat(((Number) r.get("n")).intValue()).as("images for %s", r.get("slug")).isGreaterThanOrEqualTo(2);
            assertThat(((Number) r.get("first")).intValue()).as("first sort_order for %s", r.get("slug")).isZero();
        }
        List<String> urls = jdbc.sql("select url from product_images").query(String.class).list();
        assertThat(urls).allMatch(u -> u.matches("^/products/[a-z0-9-]+/\\d+\\.webp$"));
        List<String> alts = jdbc.sql("select alt from product_images").query(String.class).list();
        assertThat(alts).allMatch(a -> !a.isBlank());
    }

    @Test
    void everyCategoryHasATileImage() {
        assertThat(jdbc.sql("select count(*) from categories where image_url is null").query(Long.class).single()).isZero();
    }
}
