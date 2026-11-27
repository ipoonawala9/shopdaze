package com.daze.content;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.ApiTestSupport;
import org.junit.jupiter.api.Test;

class ContentApiTest extends ApiTestSupport {

    @Test
    void returnsSeededPolicies() throws Exception {
        mvc.perform(get("/api/content/returns-exchanges").with(proxied()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("return & exchange policy"))
                .andExpect(jsonPath("$.bodyMarkdown").value(containsString("Exchange requests must be raised within 48 hours of delivery")));
        mvc.perform(get("/api/content/about").with(proxied()))
                .andExpect(jsonPath("$.bodyMarkdown").value(containsString("With love,")))
                .andExpect(jsonPath("$.bodyMarkdown").value(containsString("Disha.")));
        mvc.perform(get("/api/content/privacy").with(proxied()))
                .andExpect(jsonPath("$.bodyMarkdown").value(containsString("27 November 2026")))
                .andExpect(jsonPath("$.bodyMarkdown").value(not(containsString("GO THROUGH"))));
        for (String key : new String[] {"shipping", "terms"}) {
            mvc.perform(get("/api/content/" + key).with(proxied())).andExpect(status().isOk());
        }
    }

    @Test
    void unknownKey404() throws Exception {
        mvc.perform(get("/api/content/nope").with(proxied())).andExpect(status().isNotFound());
    }
}
