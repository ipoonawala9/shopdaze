package com.daze.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Small in-memory caches keep catalogue reads off the (free-tier) database. */
@Configuration
@EnableCaching
public class CacheConfig {

    @Bean
    CacheManager cacheManager() {
        CaffeineCacheManager manager = new CaffeineCacheManager("categories", "collections", "productDetail",
                "productSearch", "suggest", "content", "settings", "recommendations");
        manager.setCaffeine(Caffeine.newBuilder().maximumSize(500).expireAfterWrite(Duration.ofMinutes(5)));
        // Delhivery answers change slowly; caching them keeps quotes fast and API calls few.
        manager.registerCustomCache("delhivery-pins", Caffeine.newBuilder().maximumSize(5000).expireAfterWrite(Duration.ofHours(24)).build());
        manager.registerCustomCache("delhivery-rates", Caffeine.newBuilder().maximumSize(5000).expireAfterWrite(Duration.ofHours(6)).build());
        return manager;
    }
}
