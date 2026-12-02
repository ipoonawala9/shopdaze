package com.daze.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import com.daze.ApiTestSupport;
import com.daze.catalog.CatalogService;
import com.daze.support.Fixtures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class E2eStockResetTest extends ApiTestSupport {

    @Autowired CatalogService catalog;

    private void product(String slug, String name, String status) {
        jdbc.sql("""
                        insert into products (slug, name, category_id, mrp_paise, sale_price_paise, status)
                        select :slug, :name, id, 200000, 150000, :status from categories where slug = 'tops'""")
                .param("slug", slug).param("name", name).param("status", status).update();
    }

    private String status(String slug) {
        return jdbc.sql("select status from products where slug = :s").param("s", slug).query(String.class).single();
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("delete from products where slug like 't8-%'").update();
        Fixtures.resetInventory(jdbc);
        catalog.evictAll();
    }

    @Test
    void archivesOnlyLeftoverTestProducts() {
        product("t8-left", "e2e top 1796150395", "ACTIVE");
        product("t8-draft", "e2e top 2", "DRAFT");
        product("t8-real", "summer e2e top", "ACTIVE");
        new E2eStockReset(jdbc, catalog).run(null);
        assertThat(status("t8-left")).isEqualTo("ARCHIVED");
        assertThat(status("t8-draft")).isEqualTo("DRAFT");
        assertThat(status("t8-real")).isEqualTo("ACTIVE");
        assertThat(status("avocado-set")).isEqualTo("ACTIVE");
    }
}
