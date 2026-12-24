package com.warehouse.slotting.service;

import com.warehouse.slotting.tracing.WarehouseSpan;
import com.warehouse.slotting.exception.UseCaseException;
import com.warehouse.slotting.dto.RecommendationResponse;
import com.warehouse.slotting.dto.RecommendationItemResponse;
import com.warehouse.slotting.entity.Batch;
import com.warehouse.slotting.entity.Location;
import com.warehouse.slotting.repository.BatchRepository;
import com.warehouse.slotting.repository.StrategyConfigRepository;
import com.warehouse.slotting.repository.LocationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Objects;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class RecommendationService {
    private final BatchRepository batches;
    private final LocationRepository locations;
    private final HardConstraintsService constraints;
    private final Map<String, RankingStrategy> strategies;
    private final Clock clock;
    private final StrategyConfigRepository configs;

    public RecommendationService(BatchRepository batches, LocationRepository locations,
                                 HardConstraintsService constraints, List<RankingStrategy> strategies, Clock clock,
                                 StrategyConfigRepository configs) {
        this.configs = Objects.requireNonNull(configs, "configs");
        this.batches = batches;
        this.locations = locations;
        this.constraints = constraints;
        this.clock = Objects.requireNonNull(clock, "clock");
        this.strategies = strategies.stream()
                .collect(Collectors.toUnmodifiableMap(RankingStrategy::key, Function.identity()));
    }

    @WarehouseSpan("warehouse.recommendation")
    @Transactional(readOnly = true)
    public RecommendationResponse recommend(Long batchId, int topN) {
        return recommend(batchId, topN, NearestFeasibleStrategy.KEY);
    }

    @WarehouseSpan("warehouse.recommendation")
    @Transactional(readOnly = true)
    public RecommendationResponse recommend(Long batchId, Integer topN, String strategy) {
        return recommendWithForecast(batchId, topN, strategy, null);
    }

    @WarehouseSpan("warehouse.recommendation")
    @Transactional(readOnly = true)
    public RecommendationResponse recommendWithForecast(Long batchId, Integer topN, String strategy,
                                                         Integer forecastDays) {
        if (forecastDays != null && (forecastDays < 1 || forecastDays > DemandForecast.MAX_HORIZON_DAYS)) {
            throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT, "Forecast days must be between 1 and 90");
        }
        if (strategy == null || !strategies.containsKey(strategy)) {
            throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT, "Unsupported strategy: " + strategy);
        }
        int limit = topN == null ? configs.findDefaultTopN()
                .orElseThrow(() -> new IllegalStateException("Default strategy configuration not found")) : topN;
        if (topN == null && (limit < 1 || limit > 100)) {
            throw new IllegalStateException("Configured top_n must be between 1 and 100");
        }
        return recommend(batchId, limit, strategy, new EvaluationContext(LocalDate.now(clock), forecastDays));
    }

    @WarehouseSpan("warehouse.recommendation")
    @Transactional(readOnly = true)
    public RecommendationResponse recommend(Long batchId, int topN, String strategy,
                                            EvaluationContext context) {
        Objects.requireNonNull(context, "context");
        if (topN < 1 || topN > 100) {
            throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT, "topN must be between 1 and 100");
        }
        RankingStrategy ranking = strategy == null ? null : strategies.get(strategy);
        if (ranking == null) {
            throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT, "Unsupported strategy: " + strategy);
        }
        Batch batch = batches.findById(batchId)
                .orElseThrow(() -> new UseCaseException(UseCaseException.Kind.NOT_FOUND, "Batch not found"));
        if (BatchExpiryPolicy.isExpired(batch, context.evaluationDate())) {
            throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT, "Expired batch cannot be ranked");
        }
        var product = batch.getProduct();
        Long warehouseId = product.getWarehouse().getId();

        // Exclude physically impossible locations before Hibernate materializes them.
        // Keep the full shared constraint check (including bulk compatibility and batch status).
        List<Location> candidates = locations.findPhysicallyFeasibleCandidates(
                warehouseId, batch.getVolumeDm3(), batch.getWeightKg(),
                product.getLengthMm(), product.getWidthMm(), product.getHeightMm());
        List<Location> feasible = constraints.filterFeasible(batch, candidates);

        Map<Long, Location> byId = feasible.stream()
                .collect(Collectors.toMap(Location::getId, Function.identity()));
        var recommendations = ranking.rank(batch, feasible, topN, context).stream()
                .map(item -> {
                    Location location = Objects.requireNonNull(byId.get(item.locationId()));
                    var freeVolume = location.getVolumeCapacityDm3().subtract(location.getOccupiedVolumeDm3());
                    var freeWeight = location.getMaxWeightKg().subtract(location.getOccupiedWeightKg());
                    return new RecommendationItemResponse(item.rank(), item.locationId(), item.locationCode(),
                            item.distanceMeters(), item.explanation(), item.scoreBreakdown(), item.locationVersion(),
                            freeVolume, freeWeight, freeVolume.subtract(batch.getVolumeDm3()),
                            freeWeight.subtract(batch.getWeightKg()));
                }).toList();
        return new RecommendationResponse(batchId, strategy, feasible.size(), recommendations);
    }
}
