package com.warehouse.slotting.service;

import com.warehouse.slotting.tracing.WarehouseSpan;
import com.warehouse.slotting.config.StrategyCachingConfig;
import com.warehouse.slotting.repository.StrategyConfigRepository;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

@Service
public class WeightedScoreConfigProvider {

    private final StrategyConfigRepository repository;

    public WeightedScoreConfigProvider(
            StrategyConfigRepository repository
    ) {
        this.repository = repository;
    }

    // Successful, immutable configurations only. Concurrent misses share one database load.
    @WarehouseSpan("warehouse.config.load")
    @Cacheable(cacheNames = StrategyCachingConfig.WEIGHTED_SCORE_CONFIG, sync = true)
    public WeightedScoreConfig loadDefault() {
        var row = repository.findDefaultWeightedScore()
                .orElseThrow(() -> new IllegalStateException(
                        "Default weighted_score configuration not found"
                ));

        return new WeightedScoreConfig(
                row.distanceWeight().doubleValue(),
                row.classWeight().doubleValue(),
                row.expiryWeight().doubleValue(),
                row.utilizationWeight().doubleValue(),
                row.expiryHorizonDays()
        );
    }
}