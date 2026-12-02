package com.daze.settings;

import com.daze.site.HomeSettings;
import java.time.Instant;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Admin-editable settings stored as JSON rows, cached in memory. Admin saves go through {@link #lockStamped} and {@link #write}
 * inside the caller's transaction, then call {@link #evict()} after the commit.
 */
@Service
public class SettingsService {

    public static final String SHIPPING = "shipping";
    public static final String BUSINESS = "business";
    public static final String HOME = "home";

    /** A settings document with its row's {@code updated_at}: the version an admin's form opened. */
    public record Stamped<T>(T value, Instant updatedAt) {}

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

    /** Uncached read with its version, for the admin's forms. */
    public <T> Stamped<T> stamped(String key, Class<T> type) {
        return stamped("select value::text as value, updated_at from site_settings where key = :key", key, type);
    }

    /** Uncached read that locks the row until the caller's transaction ends, so two saves can't interleave. */
    @Transactional(propagation = Propagation.MANDATORY)
    public <T> Stamped<T> lockStamped(String key, Class<T> type) {
        return stamped("select value::text as value, updated_at from site_settings where key = :key for update", key, type);
    }

    /**
     * Replaces a settings row inside the caller's transaction and returns its new version, always later than the old one.
     * Callers evict after the commit.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Instant write(String key, Object value) {
        return jdbc.sql("""
                        update site_settings set value = cast(:value as jsonb),
                          updated_at = greatest(now(), updated_at + interval '1 microsecond')
                        where key = :key returning updated_at""")
                .param("key", key).param("value", json.writeValueAsString(value))
                .query((rs, i) -> rs.getTimestamp("updated_at").toInstant()).optional()
                .orElseThrow(() -> new IllegalStateException("no settings row " + key));
    }

    private <T> Stamped<T> stamped(String sql, String key, Class<T> type) {
        return jdbc.sql(sql).param("key", key)
                .query((rs, i) -> new Stamped<>(json.readValue(rs.getString("value"), type), rs.getTimestamp("updated_at").toInstant()))
                .single();
    }

    private <T> T read(String key, Class<T> type) {
        String raw = jdbc.sql("select value::text from site_settings where key = :key").param("key", key)
                .query(String.class).single();
        return json.readValue(raw, type);
    }
}
