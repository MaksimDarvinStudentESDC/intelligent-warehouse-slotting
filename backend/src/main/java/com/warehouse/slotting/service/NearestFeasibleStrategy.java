package com.warehouse.slotting.service;

import com.warehouse.slotting.tracing.WarehouseSpan;
import com.warehouse.slotting.dto.RecommendationItemResponse;
import com.warehouse.slotting.entity.Batch;
import com.warehouse.slotting.entity.Location;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;


@Component
public class NearestFeasibleStrategy implements RankingStrategy {
    public static final String KEY = "nearest_feasible";

    @Override
    public String key() {
        return KEY;
    }

    @Override
    @WarehouseSpan("warehouse.rank.nearest_feasible")
    public List<RecommendationItemResponse> rank(Batch batch, List<Location> feasible, int topN, EvaluationContext context) {
        List<Location> selected = TopNSelector.select(feasible, topN,
                order(Location::getDistanceToReceivingM, Location::getId));
        return IntStream
                .range(0, selected.size())
                .mapToObj(index -> {
                    Location location = selected.get(index);
                    return new RecommendationItemResponse(index + 1, location.getId(),
                            location.getCode(), location.getDistanceToReceivingM(),
                            "Passes hard constraints; nearest feasible location by distance from receiving (m)", null, location.getVersion());
                }).toList();
    }
public static <T> Comparator<T> order(java.util.function.Function<T,java.math.BigDecimal> distance, java.util.function.ToLongFunction<T> id) {
        return Comparator.comparing(distance).thenComparingLong(id);
    }
}
