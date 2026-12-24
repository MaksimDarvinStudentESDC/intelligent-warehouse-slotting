package com.warehouse.slotting.service;

import com.warehouse.slotting.tracing.WarehouseSpan;
import com.warehouse.slotting.exception.UseCaseException;
import com.warehouse.slotting.dto.RecommendationItemResponse;
import com.warehouse.slotting.entity.Batch;
import com.warehouse.slotting.entity.Location;
import com.warehouse.slotting.entity.OutboundFlow;
import com.warehouse.slotting.repository.LatestProductClassificationRepository;
import com.warehouse.slotting.repository.LatestProductClassificationRepository.ProductClasses;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

import static com.warehouse.slotting.service.RankingStrategy.distance;

@Component
public class WeightedScoreStrategy implements RankingStrategy {
    private final LatestProductClassificationRepository classification;
    private final WeightedScoreConfigProvider configProvider;

    public WeightedScoreStrategy(LatestProductClassificationRepository classification,
                                 WeightedScoreConfigProvider configProvider) {
        this.classification = classification;
        this.configProvider = configProvider;
    }

    @Override
    public String key() {
        return "weighted_score";
    }

    @Override
    @WarehouseSpan("warehouse.rank.weighted_score")
    public List<RecommendationItemResponse> rank(Batch batch, List<Location> feasible, int topN, EvaluationContext context) {
        OutboundFlow flow = batch.getProduct().getOutboundFlow();
        LocalDate evaluationDate = context.evaluationDate();
        if (BatchExpiryPolicy.isExpired(batch, evaluationDate)) {
            throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT, "Expired batch cannot be ranked");
        }
        if (feasible.isEmpty()) {
            return List.of();
        }
        for (Location location : feasible) {
            if (location.getVolumeCapacityDm3() == null || location.getOccupiedVolumeDm3() == null) {
                throw new IllegalArgumentException("Missing location volume data");
            }
        }
        var config = configProvider.loadDefault();
        var calculator = new WeightedScoreCalculator(config);
        boolean urgent = batch.getExpiryDate() != null &&
                ChronoUnit.DAYS.between(evaluationDate, batch.getExpiryDate()) < config.expiryHorizonDays();
        var bounds = WeightedScoreCalculator.bounds(feasible.stream()
                .map(l -> distance(l, flow)).toList());

        var classes = classification.findLatest(
                batch.getProduct().getWarehouse().getId(), batch.getProduct().getId());
        String abc = classes.map(ProductClasses::abc).orElse(null);
        String xyz = classes.map(ProductClasses::xyz).orElse(null);

        double proximityShare = context.forecastDays() == null ? 0.0 : classes
                .filter(c -> c.coversForecastDate(evaluationDate, context.forecastDays()))
                .map(c -> DemandForecast.estimate(classification.dailyQuantities(
                        batch.getProduct().getId(), c.windowStart(), c.windowEnd())))
                .map(forecast -> forecast.proximityShare().doubleValue())
                .orElse(0.0);

        record Scored(Location location, WeightedScoreCalculator.ScoreBreakdown score) {}
        // Compute every feasible candidate's score once, retaining only the best topN.
        // Distance bounds above still include ALL feasible locations.
        List<Scored> selected = TopNSelector.selectMapped(feasible, topN,
                l -> new Scored(l, calculator.calculate(
                        distance(l, flow), bounds, abc, xyz, batch.getExpiryDate(), evaluationDate,
                        batch.getVolumeDm3(),
                        l.getVolumeCapacityDm3().subtract(l.getOccupiedVolumeDm3()),
                        urgent ? PickFrequencyZoneResolver.resolveLocationTier(l, flow) : null, proximityShare)),
                order((Scored s) -> s.score().total(),
                        s -> distance(s.location(), flow), s -> s.location().getId()));
        return IntStream
                .range(0, selected.size())
                .mapToObj(index -> {
                    Scored item = selected.get(index);
                    var s = item.score();
                    String explanation = "Passes hard constraints; weighted score uses distance, ABC/XYZ, "
                            + "expiry accessibility and volume fit"
                            + (s.classificationMissing() ? "; classification missing (neutral)" : "")
                            + (proximityShare > 0 ? "; forecast favors proximity within the ABC/XYZ factor" : "")
                            + (s.expiryUnknown() ? "; expiry unknown (neutral)" : "");
                    return new RecommendationItemResponse(index + 1, item.location().getId(),
                            item.location().getCode(), distance(item.location(), flow),
                            explanation, s, item.location().getVersion());
                }).toList();
    }
public static <T> Comparator<T> order(java.util.function.ToDoubleFunction<T> score, java.util.function.Function<T,java.math.BigDecimal> distance, java.util.function.ToLongFunction<T> id) {
        return Comparator.comparingDouble(score).reversed().thenComparing(distance).thenComparingLong(id);
    }
}
