package com.daze.catalog;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProductSearchTest extends CatalogTestSupport {

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    @Test
    void typoStillFinds() throws Exception {
        api("/api/products?q=lemonde").andExpect(jsonPath("$.items[0].slug").value("lemonade-set"));
    }

    @Test
    void nicknameSearch() throws Exception {
        api("/api/products?q=" + enc("green set")).andExpect(jsonPath("$.items[0].slug").value("avocado-set"));
    }

    @Test
    void multiWordSearch() throws Exception {
        api("/api/products?q=" + enc("striped dress")).andExpect(jsonPath("$.items[*].slug").value(hasItem("rosie-sip-mini-dress")));
    }

    @Test
    void suggestLimitsAndMinLength() throws Exception {
        api("/api/search/suggest?q=a").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        api("/api/search/suggest?q=dr").andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(lessThanOrEqualTo(6)))
                .andExpect(jsonPath("$[0].slug").value(org.hamcrest.Matchers.containsString("dress")))
                .andExpect(jsonPath("$[*].salePrice").value(everyItem(org.hamcrest.Matchers.greaterThan(0))));
        api("/api/search/suggest?q=lem").andExpect(jsonPath("$[0].name").value(startsWith("Lemonade")));
    }

    @Test
    void hostileSearchInputNeverErrors() throws Exception {
        for (String q : List.of("'; drop table products; --", "%", "&|!:*", "\"unterminated", "🍒", "a".repeat(5000), "<script>", "\\", "--", "()", "dress\u0000", "dr\u0000")) {
            api("/api/products?q=" + enc(q)).andExpect(status().isOk());
            api("/api/search/suggest?q=" + enc(q)).andExpect(status().isOk());
        }
    }
}
