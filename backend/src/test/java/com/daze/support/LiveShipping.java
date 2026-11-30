package com.daze.support;

import com.daze.settings.SettingsService;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Switches tests onto Delhivery live rates (origin pincode + pickup location set, fake client reset,
 * rate caches cleared) and back. Everything else runs on Plan 2's flat fees because the seeded origin
 * pincode is null.
 */
public final class LiveShipping {

    private LiveShipping() {}

    public static void on(JdbcClient jdbc, SettingsService settings, CacheManager caches, FakeDelhiveryClient fake) {
        fake.reset();
        clear(caches);
        jdbc.sql("update site_settings set value = value || '{\"originPincode\": \"400001\", \"pickupLocation\": \"Daze Studio\"}'::jsonb where key = 'shipping'")
                .update();
        settings.evict();
    }

    public static void off(JdbcClient jdbc, SettingsService settings, CacheManager caches, FakeDelhiveryClient fake) {
        fake.reset();
        clear(caches);
        jdbc.sql("update site_settings set value = value || '{\"originPincode\": null, \"pickupLocation\": null, \"returnAddress\": null}'::jsonb where key = 'shipping'")
                .update();
        settings.evict();
    }

    private static void clear(CacheManager caches) {
        for (String name : new String[] {"delhivery-pins", "delhivery-rates"}) {
            var cache = caches.getCache(name);
            if (cache != null) cache.clear();
        }
    }
}
