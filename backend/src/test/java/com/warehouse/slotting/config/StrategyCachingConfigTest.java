package com.warehouse.slotting.config;

import com.warehouse.slotting.repository.StrategyConfigRepository;
import com.warehouse.slotting.repository.StrategyConfigRepository.StrategyConfigRow;
import com.warehouse.slotting.service.WeightedScoreConfig;
import com.warehouse.slotting.service.WeightedScoreConfigProvider;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static com.warehouse.slotting.config.StrategyCachingConfig.WEIGHTED_SCORE_CONFIG;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StrategyCachingConfigTest {
    private static StrategyConfigRow row(int version, int expiryDays) {
        return new StrategyConfigRow((long) version, "test-config", version,
                new BigDecimal("0.50"), new BigDecimal("0.20"),
                new BigDecimal("0.15"), new BigDecimal("0.15"), expiryDays);
    }

    private static AnnotationConfigApplicationContext productionContext(StrategyConfigRepository repository,
                                                                          Map<String, Object> properties) {
        var ctx = new AnnotationConfigApplicationContext();
        ctx.getEnvironment().getPropertySources().addFirst(new MapPropertySource("cache-test", properties));
        ctx.registerBean(StrategyConfigRepository.class, () -> repository);
        ctx.register(StrategyCachingConfig.class, WeightedScoreConfigProvider.class);
        ctx.refresh();
        return ctx;
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EnableCaching
    static class TestCaching {}

    private static AnnotationConfigApplicationContext timedContext(StrategyConfigRepository repository,
                                                                     AtomicLong nanos) {
        var ctx = new AnnotationConfigApplicationContext();
        ctx.registerBean(StrategyConfigRepository.class, () -> repository);
        ctx.registerBean(CacheManager.class,
                () -> StrategyCachingConfig.createCacheManager(true, 60, nanos::get));
        ctx.register(TestCaching.class, WeightedScoreConfigProvider.class);
        ctx.refresh();
        return ctx;
    }

    private static CaffeineCache cache(AnnotationConfigApplicationContext ctx) {
        return (CaffeineCache) ctx.getBean(CacheManager.class).getCache(WEIGHTED_SCORE_CONFIG);
    }

    @Test
    void repeatedRequestsUseOneDatabaseLoadAndRecordStatistics() {
        var repo = mock(StrategyConfigRepository.class);
        when(repo.findDefaultWeightedScore()).thenReturn(Optional.of(row(1, 30)));
        try (var ctx = productionContext(repo, Map.of())) {
            var provider = ctx.getBean(WeightedScoreConfigProvider.class);
            assertTrue(AopUtils.isAopProxy(provider));
            var expected = new WeightedScoreConfig(0.5, 0.2, 0.15, 0.15, 30);
            for (int i = 0; i < 20; i++) assertEquals(expected, provider.loadDefault());
            verify(repo, times(1)).findDefaultWeightedScore();
            var nativeCache = cache(ctx).getNativeCache();
            assertEquals(1, nativeCache.estimatedSize());
            assertEquals(1, nativeCache.policy().eviction().orElseThrow().getMaximum());
            assertEquals(1, nativeCache.stats().missCount());
            assertEquals(19, nativeCache.stats().hitCount());
            assertEquals(Duration.ofSeconds(60), nativeCache.policy().expireAfterWrite().orElseThrow().getExpiresAfter());
            assertNull(ctx.getBean(CacheManager.class).getCache("unregisteredCache"));
        }
    }

    @Test
    void expirationIsBasedOnWriteAndReloadsEvenAfterARecentHit() {
        var repo = mock(StrategyConfigRepository.class);
        when(repo.findDefaultWeightedScore()).thenReturn(Optional.of(row(1, 30)), Optional.of(row(2, 45)));
        var nanos = new AtomicLong();
        try (var ctx = timedContext(repo, nanos)) {
            var provider = ctx.getBean(WeightedScoreConfigProvider.class);
            assertEquals(30, provider.loadDefault().expiryHorizonDays());
            nanos.addAndGet(Duration.ofSeconds(59).toNanos());
            assertEquals(30, provider.loadDefault().expiryHorizonDays());
            nanos.addAndGet(Duration.ofSeconds(2).toNanos());
            assertEquals(45, provider.loadDefault().expiryHorizonDays());
            assertEquals(45, provider.loadDefault().expiryHorizonDays());
            verify(repo, times(2)).findDefaultWeightedScore();
            assertEquals(2, cache(ctx).getNativeCache().stats().missCount());
        }
    }

    @Test
    void clearingCacheAllowsImmediateReload() {
        var repo = mock(StrategyConfigRepository.class);
        when(repo.findDefaultWeightedScore()).thenReturn(Optional.of(row(1, 30)), Optional.of(row(2, 45)));
        try (var ctx = productionContext(repo, Map.of())) {
            var provider = ctx.getBean(WeightedScoreConfigProvider.class);
            assertEquals(30, provider.loadDefault().expiryHorizonDays());
            cache(ctx).clear();
            assertEquals(45, provider.loadDefault().expiryHorizonDays());
            verify(repo, times(2)).findDefaultWeightedScore();
        }
    }

    @Test
    void missingOrInvalidConfigurationIsNotCached() {
        var repo = mock(StrategyConfigRepository.class);
        when(repo.findDefaultWeightedScore()).thenReturn(Optional.empty(), Optional.of(row(1, 0)),
                Optional.of(row(2, 30)));
        try (var ctx = productionContext(repo, Map.of())) {
            var provider = ctx.getBean(WeightedScoreConfigProvider.class);
            assertThrows(IllegalStateException.class, provider::loadDefault);
            assertThrows(IllegalArgumentException.class, provider::loadDefault);
            assertEquals(30, provider.loadDefault().expiryHorizonDays());
            assertEquals(30, provider.loadDefault().expiryHorizonDays());
            verify(repo, times(3)).findDefaultWeightedScore();
        }
    }

    @Test
    void concurrentColdRequestsShareOneDatabaseLoad() throws Exception {
        var repo = mock(StrategyConfigRepository.class);
        var ready = new CountDownLatch(8);
        var start = new CountDownLatch(1);
        var loading = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(repo.findDefaultWeightedScore()).thenAnswer(invocation -> {
            loading.countDown();
            if (!release.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Test loader timed out");
            return Optional.of(row(1, 30));
        });
        try (var ctx = productionContext(repo, Map.of());
             var executor = Executors.newFixedThreadPool(8)) {
            var provider = ctx.getBean(WeightedScoreConfigProvider.class);
            var results = new ArrayList<java.util.concurrent.Future<WeightedScoreConfig>>();
            try {
                for (int i = 0; i < 8; i++) {
                    results.add(executor.submit(() -> {
                        ready.countDown();
                        if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Test start timed out");
                        return provider.loadDefault();
                    }));
                }
                assertTrue(ready.await(10, TimeUnit.SECONDS));
                start.countDown();
                assertTrue(loading.await(10, TimeUnit.SECONDS));
                release.countDown();
                for (var result : results) assertEquals(30, result.get(10, TimeUnit.SECONDS).expiryHorizonDays());
                verify(repo, times(1)).findDefaultWeightedScore();
            } finally {
                start.countDown();
                release.countDown();
            }
        }
    }

    @Test
    void disabledCacheMakesEveryReadReachTheRepository() {
        var repo = mock(StrategyConfigRepository.class);
        when(repo.findDefaultWeightedScore()).thenReturn(Optional.of(row(1, 30)), Optional.of(row(2, 45)));
        try (var ctx = productionContext(repo, Map.of("warehouse.cache.strategy-config.enabled", false))) {
            var provider = ctx.getBean(WeightedScoreConfigProvider.class);
            assertInstanceOf(NoOpCacheManager.class, ctx.getBean(CacheManager.class));
            assertEquals(30, provider.loadDefault().expiryHorizonDays());
            assertEquals(45, provider.loadDefault().expiryHorizonDays());
            verify(repo, times(2)).findDefaultWeightedScore();
        }
    }

    @Test
    void invalidTtlIsRejectedInsteadOfCreatingUnboundedCache() {
        assertThrows(IllegalArgumentException.class,
                () -> StrategyCachingConfig.createCacheManager(true, 0, System::nanoTime));
        assertThrows(IllegalArgumentException.class,
                () -> StrategyCachingConfig.createCacheManager(true, 301, System::nanoTime));
        assertDoesNotThrow(() -> StrategyCachingConfig.createCacheManager(true, 1, System::nanoTime));
        assertDoesNotThrow(() -> StrategyCachingConfig.createCacheManager(true, 300, System::nanoTime));
    }
}
