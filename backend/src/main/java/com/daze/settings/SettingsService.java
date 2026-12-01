package com.daze.settings;

import com.daze.site.HomeSettings;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Admin-editable settings stored as JSON rows, cached in memory. Admin saves go through {@link #lockFresh} and {@link #write}
 * inside the caller's transaction, then call {@link #evict()} after the commit.
 */
@Service
public class SettingsService {

    public static final String SHIPPING = "shipping";
    public static final String BUSINESS = "business";
    public static final String HOME = "home";

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public SettingsService(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Cacheable(value = "settings", key = "'shipping'")
    public ShippingSettings shipping() {
        return read(SHIPPING, ShippingSettings.class);
    }

    @Cacheable(value = "settings", key = "'business'")
    public BusinessSettings business() {
        return read(BUSINESS, BusinessSettings.class);
    }

    @Cacheable(value = "settings", key = "'home'")
    public HomeSettings home() {
        return read(HOME, HomeSettings.class);
    }

    @CacheEvict(value = "settings", allEntries = true)
    public void evict() {}

    /** Uncached read, for the admin's forms. */
    public <T> T fresh(String key, Class<T> type) {
        return read(key, type);
    }

    /** Uncached read that locks the row until the caller's transaction ends, so two saves can't interleave. */
    @Transactional(propagation = Propagation.MANDATORY)
    public <T> T lockFresh(String key, Class<T> type) {
        String raw = jdbc.sql("select value::text from site_settings where key = :key for update").param("key", key)
                .query(String.class).single();
        return json.readValue(raw, type);
    }

    /** Replaces a settings row inside the caller's transaction. Callers evict after the commit. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void write(String key, Object value) {
        int rows = jdbc.sql("update site_settings set value = cast(:value as jsonb), updated_at = now() where key = :key")
                .param("key", key).param("value", json.writeValueAsString(value)).update();
        if (rows != 1) {
            throw new IllegalStateException("no settings row " + key);
        }
    }

    private <T> T read(String key, Class<T> type) {
        String raw = jdbc.sql("select value::text from site_settings where key = :key").param("key", key)
                .query(String.class).single();
        return json.readValue(raw, type);
    }
}
