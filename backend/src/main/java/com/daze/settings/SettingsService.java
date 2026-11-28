package com.daze.settings;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/** Admin-editable settings stored as JSON rows, cached in memory (Plan 4's admin evicts on save). */
@Service
public class SettingsService {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public SettingsService(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Cacheable(value = "settings", key = "'shipping'")
    public ShippingSettings shipping() {
        return read("shipping", ShippingSettings.class);
    }

    @Cacheable(value = "settings", key = "'business'")
    public BusinessSettings business() {
        return read("business", BusinessSettings.class);
    }

    @CacheEvict(value = "settings", allEntries = true)
    public void evict() {}

    private <T> T read(String key, Class<T> type) {
        String raw = jdbc.sql("select value::text from site_settings where key = :key").param("key", key)
                .query(String.class).single();
        return json.readValue(raw, type);
    }
}
