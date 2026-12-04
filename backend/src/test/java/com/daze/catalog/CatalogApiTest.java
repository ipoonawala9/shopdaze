package com.daze.catalog;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.hamcrest.Matchers.containsString;

import org.junit.jupiter.api.Test;

class CatalogApiTest extends CatalogTestSupport {

    @Test
    void listsSixActiveProducts() throws Exception {
        api("/api/products").andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(6))
                .andExpect(jsonPath("$.items.length()").value(6))
                .andExpect(jsonPath("$.items[0].slug").value("avocado-set"));
    }

    @Test
    void filtersByCategory() throws Exception {
        api("/api/products?category=sets").andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].slug").value(containsInAnyOrder("avocado-set", "lemonade-set")));
    }

    @Test
    void filtersByCollection() throws Exception {
        api("/api/products?collection=whats-on-the-menu").andExpect(jsonPath("$.total").value(6));
        api("/api/products?collection=nope").andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void sizeFilterIgnoresOutOfStock() throws Exception {
        exec("update product_variants set stock = 0 where size = 'S' and product_id = (select id from products where slug = 'cherry-berry-top')");
        api("/api/products?sizes=S").andExpect(jsonPath("$.items[*].slug").value(not(hasItem("cherry-berry-top"))));
        api("/api/products?sizes=M").andExpect(jsonPath("$.items[*].slug").value(hasItem("cherry-berry-top")));
    }

    @Test
    void sortsByPriceAsc() throws Exception {
        api("/api/products?sort=price_asc")
                .andExpect(jsonPath("$.items[0].slug").value("cherry-berry-top"))
                .andExpect(jsonPath("$.items[0].salePrice").value(89900))
                .andExpect(jsonPath("$.items[5].salePrice").value(127400));
    }

    @Test
    void sortsByPriceDesc() throws Exception {
        api("/api/products?sort=price_desc").andExpect(jsonPath("$.items[0].salePrice").value(127400));
    }

    @Test
    void draftProductsHidden() throws Exception {
        exec("update products set status = 'DRAFT' where slug = 'lemonade-set'");
        api("/api/products").andExpect(jsonPath("$.total").value(5));
        api("/api/products/lemonade-set").andExpect(status().isNotFound());
    }

    @Test
    void detailShowsDiscount() throws Exception {
        api("/api/products/avocado-set").andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Avocado Set"))
                .andExpect(jsonPath("$.nickname").value("green set"))
                .andExpect(jsonPath("$.mrp").value(169900))
                .andExpect(jsonPath("$.salePrice").value(127400))
                .andExpect(jsonPath("$.discountPercent").value(25))
                .andExpect(jsonPath("$.category.slug").value("sets"))
                .andExpect(jsonPath("$.fabricCare").value(containsString("Linen-cotton blend")))
                .andExpect(jsonPath("$.sizes[*].size").value(containsInAnyOrder("XS", "S", "M", "L")))
                .andExpect(jsonPath("$.sizes[*].inStock").value(containsInAnyOrder(true, true, true, true)))
                .andExpect(content().string(not(containsString("stock\""))));
    }

    @Test
    void unknownSlug404() throws Exception {
        api("/api/products/does-not-exist").andExpect(status().isNotFound());
    }

    @Test
    void soldOutFlag() throws Exception {
        exec("update product_variants set stock = 0 where product_id = (select id from products where slug = 'pina-colada-pants')");
        api("/api/products?category=bottoms").andExpect(jsonPath("$.items[0].soldOut").value(true));
        api("/api/products/pina-colada-pants").andExpect(jsonPath("$.sizes[*].inStock").value(containsInAnyOrder(false, false, false, false)));
    }

    @Test
    void facetsReflectFilter() throws Exception {
        api("/api/products?category=dresses")
                .andExpect(jsonPath("$.facets.colours").value(hasItems("white", "peach")))
                .andExpect(jsonPath("$.facets.colours").value(not(hasItem("yellow"))))
                .andExpect(jsonPath("$.facets.sizes").value(containsInAnyOrder("XS", "S", "M", "L")))
                .andExpect(jsonPath("$.facets.minPrice").value(112400))
                .andExpect(jsonPath("$.facets.maxPrice").value(112400));
    }

    @Test
    void colourAndPriceAndSaleFilters() throws Exception {
        api("/api/products?colours=yellow").andExpect(jsonPath("$.items[*].slug").value(containsInAnyOrder("lemonade-set")));
        api("/api/products?maxPrice=100000").andExpect(jsonPath("$.items[*].slug").value(containsInAnyOrder("cherry-berry-top", "pina-colada-pants")));
        api("/api/products?onSale=true").andExpect(jsonPath("$.total").value(6));
    }

    @Test
    void categoriesWithCounts() throws Exception {
        api("/api/categories").andExpect(status().isOk())
                .andExpect(jsonPath("$[*].slug").value(containsInAnyOrder("sets", "tops", "dresses", "bottoms")))
                .andExpect(jsonPath("$[?(@.slug == 'sets')].productCount").value(hasItem(2)));
    }

    @Test
    void collections() throws Exception {
        api("/api/collections").andExpect(jsonPath("$[0].slug").value("whats-on-the-menu"));
        api("/api/collections/whats-on-the-menu").andExpect(jsonPath("$.name").value("what's on the menu?"));
        api("/api/collections/nope").andExpect(status().isNotFound());
    }

    @Test
    void christmasIsListedAsComingSoon() throws Exception {
        api("/api/collections")
                .andExpect(jsonPath("$[?(@.slug == 'christmas')].state").value("COMING_SOON"))
                .andExpect(jsonPath("$[?(@.slug == 'christmas')].teaser").value((Object) null)) // the chip already says it
                .andExpect(jsonPath("$[?(@.slug == 'whats-on-the-menu')].description").value("playful prints, sunny stripes and easy silhouettes."))
                .andExpect(jsonPath("$[?(@.slug == 'whats-on-the-menu')].bannerUrl").value("/lifestyle/group-1.webp"));
        api("/api/products?collection=christmas").andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void cardsCarryUpToSixPhotosAndNoVideos() throws Exception {
        var id = jdbc.sql("select id from products where slug = 'avocado-set'").query(java.util.UUID.class).single();
        jdbc.sql("insert into product_images (product_id, url, alt, sort_order, kind) values (:p, '/t4/clip.mp4', 'x', -1, 'VIDEO')").param("p", id).update();
        for (int i = 0; i < 8; i++) {
            jdbc.sql("insert into product_images (product_id, url, alt, sort_order) values (:p, :u, 'x', :o)")
                    .param("p", id).param("u", "/t4/" + i + ".webp").param("o", 100 + i).update();
        }
        try {
            catalog.evictAll();
            var first = jdbc.sql("select url from product_images where product_id = :p and kind = 'IMAGE' order by sort_order, id limit 1")
                    .param("p", id).query(String.class).single();
            api("/api/products?q=avocado").andExpect(jsonPath("$.items[0].slug").value("avocado-set"))
                    .andExpect(jsonPath("$.items[0].photos.length()").value(6))
                    .andExpect(jsonPath("$.items[0].photos[0]").value(first))
                    .andExpect(jsonPath("$.items[0].image").value(first));
        } finally {
            jdbc.sql("delete from product_images where url like '/t4/%'").update();
            catalog.evictAll();
        }
    }

    @Test
    void malformedFiltersAreRejectedOrClamped() throws Exception {
        api("/api/products?minPrice=abc").andExpect(status().isBadRequest());
        api("/api/products?sort=bogus").andExpect(status().isBadRequest());
        api("/api/products?page=-1").andExpect(status().isBadRequest());
        api("/api/products?sizes=XXL").andExpect(status().isBadRequest());
        api("/api/products?pageSize=10000").andExpect(status().isOk()).andExpect(jsonPath("$.pageSize").value(48));
        api("/api/products?pageSize=0").andExpect(status().isOk()).andExpect(jsonPath("$.pageSize").value(1));
    }

    @org.springframework.beans.factory.annotation.Autowired org.springframework.cache.CacheManager caches;

    @Test
    void suggestionsAreCached() throws Exception {
        client().get("/api/search/suggest?q=lemonade").andExpect(status().isOk());
        var cache = caches.getCache("suggest");
        org.assertj.core.api.Assertions.assertThat(cache).isNotNull();
        org.assertj.core.api.Assertions.assertThat(cache.get("lemonade")).isNotNull();
    }

    @Test
    void productsBySlugsKeepsOrder() throws Exception {
        api("/api/products?slugs=pina-colada-pants,no-such-piece,avocado-set,pina-colada-pants")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].slug").value(org.hamcrest.Matchers.contains("pina-colada-pants", "avocado-set")))
                .andExpect(jsonPath("$.total").value(2));
        String thirteen = String.join(",", java.util.Collections.nCopies(13, "avocado-set"));
        api("/api/products?slugs=" + thirteen).andExpect(status().isBadRequest());
    }
}
