package com.daze.catalog;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.daze.ApiTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** Catalogue tests mutate the shared seed; this puts it back after each test. */
abstract class CatalogTestSupport extends ApiTestSupport {

    @Autowired CatalogService catalog;

    protected ResultActions api(String path) throws Exception {
        // A URI (not a template string) so percent-escapes such as %00 reach the server as-is.
        return mvc.perform(get(java.net.URI.create(path)).with(proxied(freshIp())));
    }

    protected void exec(String sql, Object... params) {
        var spec = jdbc.sql(sql);
        for (Object p : params) {
            spec = spec.param(p);
        }
        spec.update();
        catalog.evictAll();
    }

    @AfterEach
    void restoreSeed() {
        jdbc.sql("update product_variants set stock = 10").update();
        jdbc.sql("update products set status = 'ACTIVE'").update();
        catalog.evictAll();
    }
}
