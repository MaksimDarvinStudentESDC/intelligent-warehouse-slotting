package com.warehouse.slotting.config;

import com.warehouse.slotting.repository.StrategyConfigRepository;
import com.warehouse.slotting.service.WeightedScoreConfig;
import com.warehouse.slotting.service.WeightedScoreConfigProvider;
import com.warehouse.slotting.support.WarehouseTestDatabase;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.autoconfigure.metrics.cache.CacheMetricsAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.warehouse.slotting.config.StrategyCachingConfig.WEIGHTED_SCORE_CONFIG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class StrategyCachingPostgresTest {
    private ApplicationContextRunner context(StrategyConfigRepository repo) {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(CacheMetricsAutoConfiguration.class))
                .withUserConfiguration(StrategyCachingConfig.class, WeightedScoreConfigProvider.class)
                .withBean(StrategyConfigRepository.class, () -> repo)
                .withBean(PrometheusMeterRegistry.class, () -> new PrometheusMeterRegistry(PrometheusConfig.DEFAULT));
    }

    @Test
    void realDatabaseReadsAreReducedAndPrometheusReportsHitsAndMisses() {
        try (var db = WarehouseTestDatabase.start()) {
            var expected = new WeightedScoreConfig(0.5, 0.2, 0.15, 0.15, 30);
            var uncachedRepo = spy(new StrategyConfigRepository(db.jdbc()));
            context(uncachedRepo).withPropertyValues("warehouse.cache.strategy-config.enabled=false").run(ctx -> {
                assertThat(ctx).hasNotFailed();
                var provider = ctx.getBean(WeightedScoreConfigProvider.class);
                for (int i = 0; i < 20; i++) assertEquals(expected, provider.loadDefault());
                verify(uncachedRepo, times(20)).findDefaultWeightedScore();
            });

            var cachedRepo = spy(new StrategyConfigRepository(db.jdbc()));
            context(cachedRepo).run(ctx -> {
                assertThat(ctx).hasNotFailed();
                var provider = ctx.getBean(WeightedScoreConfigProvider.class);
                for (int i = 0; i < 20; i++) assertEquals(expected, provider.loadDefault());
                verify(cachedRepo, times(1)).findDefaultWeightedScore();

                var registry = ctx.getBean(PrometheusMeterRegistry.class);
                assertEquals(19.0, registry.get("cache.gets").tags("cache", WEIGHTED_SCORE_CONFIG, "result", "hit")
                        .functionCounter().count());
                assertEquals(1.0, registry.get("cache.gets").tags("cache", WEIGHTED_SCORE_CONFIG, "result", "miss")
                        .functionCounter().count());
                assertEquals(1.0, registry.get("cache.size").tag("cache", WEIGHTED_SCORE_CONFIG).gauge().value());
                var scrape = registry.scrape();
                assertThat(scrape).contains("cache_gets_total", "cache_size", "cache=\"" + WEIGHTED_SCORE_CONFIG + "\"");
                System.out.println("CACHE_EVIDENCE requests=20 uncached_config_queries=20 cached_config_queries=1 hits=19 misses=1");
                scrape.lines()
                        .filter(line -> line.startsWith("cache_gets_total{") || line.startsWith("cache_size{"))
                        .filter(line -> line.contains("cache=\"" + WEIGHTED_SCORE_CONFIG + "\""))
                        .forEach(line -> System.out.println("CACHE_METRIC " + line));

                // topN remains live: it is mutable even for a frozen strategy profile.
                assertEquals(5, cachedRepo.findDefaultTopN().orElseThrow());
                db.jdbc().update("update strategy_configs set top_n = 7 where is_default");
                assertEquals(7, cachedRepo.findDefaultTopN().orElseThrow());

                // Maintenance switches the default row atomically; the cached value is bounded by the TTL.
                var tx = new TransactionTemplate(new DataSourceTransactionManager(db.jdbc().getDataSource()));
                tx.executeWithoutResult(status -> {
                    db.jdbc().update("update strategy_configs set is_default = false where is_default");
                    db.jdbc().update("""
                            insert into strategy_configs
                                (name, version, strategy_code, w_distance, w_class, w_shelf_life, w_density,
                                 low_shelf_life_days, top_n, is_default, frozen_at)
                            values ('Cache test profile', 1, 'weighted_score', 0.4, 0.2, 0.2, 0.2,
                                    45, 7, true, now())
                            """);
                });
                assertEquals(expected, provider.loadDefault());
                ctx.getBean(CacheManager.class).getCache(WEIGHTED_SCORE_CONFIG).clear();
                assertEquals(new WeightedScoreConfig(0.4, 0.2, 0.2, 0.2, 45), provider.loadDefault());
                verify(cachedRepo, times(2)).findDefaultWeightedScore();
            });
        }
    }
}
