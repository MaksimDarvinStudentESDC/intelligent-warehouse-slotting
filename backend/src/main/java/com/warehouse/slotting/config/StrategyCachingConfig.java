package com.warehouse.slotting.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.cache.support.SimpleCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.List;

@Configuration(proxyBeanMethods = false)
@EnableCaching
public class StrategyCachingConfig {
    public static final String WEIGHTED_SCORE_CONFIG = "weightedScoreConfig";

    @Bean
    public CacheManager cacheManager(
            @Value("${warehouse.cache.strategy-config.enabled:true}") boolean enabled,
            @Value("${warehouse.cache.strategy-config.ttl-seconds:60}") long ttlSeconds) {
        return createCacheManager(enabled, ttlSeconds, Ticker.systemTicker());
    }

    // Package-visible factory allows deterministic expiry tests without sleeping.
    static CacheManager createCacheManager(boolean enabled, long ttlSeconds, Ticker ticker) {
        if (!enabled) return new NoOpCacheManager();
        if (ttlSeconds < 1 || ttlSeconds > 300) {
            throw new IllegalArgumentException("Strategy configuration cache TTL must be between 1 and 300 seconds");
        }

        // A single, pre-registered cache: exactly one global active weighted-score configuration.
        // expireAfterWrite bounds staleness even when requests arrive continuously.
        var nativeCache = Caffeine.newBuilder()
                .maximumSize(1)
                .expireAfterWrite(Duration.ofSeconds(ttlSeconds))
                .ticker(ticker)
                .recordStats()
                .build();
        var manager = new SimpleCacheManager();
        manager.setCaches(List.of(new CaffeineCache(WEIGHTED_SCORE_CONFIG, nativeCache, false)));
        return manager;
    }
}
