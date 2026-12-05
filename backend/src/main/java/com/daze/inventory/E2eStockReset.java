package com.daze.inventory;

import com.daze.catalog.CatalogService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * End-to-end tests only (profile "e2e"): browser tests buy real stock from the local database, so each
 * e2e API boot puts every size back to 10, drops open holds, archives products earlier runs left behind and gives
 * the courier a pickup location if the database has none. It runs before the storefront build,
 * which may prerender stock. Never active in production.
 */
@Profile("e2e")
@Component
class E2eStockReset implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(E2eStockReset.class);

    private final JdbcClient jdbc;
    private final CatalogService catalog;

    E2eStockReset(JdbcClient jdbc, CatalogService catalog) {
        this.jdbc = jdbc;
        this.catalog = catalog;
    }

    @Override
    public void run(ApplicationArguments args) {
        jdbc.sql("update stock_reservations set released_at = now() where released_at is null and consumed_at is null").update();
        jdbc.sql("update product_variants set stock = 10").update();
        // products earlier admin specs left published; their photos only ever existed in the Cloudinary stand-in
        int archived = jdbc.sql("update products set status = 'ARCHIVED', updated_at = now() where status = 'ACTIVE' and name like 'e2e top %'").update();
        // a fresh database (as in CI) has no courier pickup location, and shipments refuse to start without one
        jdbc.sql("""
                update site_settings set value = jsonb_set(value, '{pickupLocation}', '"Daze E2E"'), updated_at = now()
                where key = 'shipping' and coalesce(value->>'pickupLocation', '') = ''""").update();
        catalog.evictAll();
        log.info("e2e: stock reset to 10 per size, {} leftover test products archived", archived);
    }
}
