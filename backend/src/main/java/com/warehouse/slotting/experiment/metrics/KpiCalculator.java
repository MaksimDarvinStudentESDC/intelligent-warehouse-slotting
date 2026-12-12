package com.warehouse.slotting.experiment.metrics;

import com.warehouse.slotting.experiment.model.*;
import com.warehouse.slotting.experiment.model.SimulationResult.*;
import com.warehouse.slotting.entity.*;

import java.math.*;
import java.util.*;
import java.time.temporal.ChronoUnit;

public final class KpiCalculator {
    public record Metrics(Double kpi1, long kpi2, Double kpi3, long kpi4, Double si1, Double si2, long accepted,
                          long rejected, BigDecimal rejectedVolume, long shortLifeCount, long runtimeMs,
                          Map<Integer, Double> checkpointUtilization) {
    }

    private Double ratio(double a, double b) {
        return b == 0 ? null : a / b;
    }

    public Metrics calculate(WarehouseSnapshot snapshot, SimulationResult result, ExperimentConfig config) {
        var putaways = result.operations().stream().filter(o -> o.type() == OperationType.PUTAWAY).toList();
        var rejected = result.operations().stream().filter(o -> o.type() == OperationType.REJECTION).toList();
        double distance = putaways.stream().mapToDouble(o -> o.receivingDistanceM().add(o.destinationDistanceM()).doubleValue()).sum();
        double capacity = snapshot.locations().values().stream().filter(l -> l.active() && l.zoneType() == ZoneType.STORAGE).mapToDouble(l -> l.volumeCapacityDm3().doubleValue()).sum();
        Map<Long, WarehouseSnapshot.Batch> batches = new HashMap<>();
        snapshot.initialStock().forEach(b -> batches.put(b.id(), b));
        snapshot.arrivals().forEach(b -> batches.put(b.id(), b));
        var date = result.checkpoints().isEmpty() ? snapshot.definition().startDate() : result.checkpoints().get(result.checkpoints().size() - 1).date();
        double occupied = 0;
        long shortCount = 0, fast = 0;
        for (var e : result.finalPlacements().entrySet()) {
            var b = batches.get(e.getKey());
            var l = snapshot.locations().get(e.getValue());
            if (l.active() && l.zoneType() == ZoneType.STORAGE) occupied += b.volumeDm3().doubleValue();
            if (b.expiryDate() != null) {
                long days = ChronoUnit.DAYS.between(date, b.expiryDate());
                if (days >= 0 && days < config.shortShelfLifeDays()) {
                    shortCount++;
                    if (l.tierFor(snapshot.products().get(b.productId()).outboundFlow()) == AccessTier.FAST) fast++;
                }
            }
        }
        Map<Integer, Double> checkpoints = new TreeMap<>();
        result.checkpoints().forEach(c -> checkpoints.put(c.number(), ratio(100 * c.occupiedVolumeDm3().doubleValue(), capacity)));
        return new Metrics(ratio(distance, putaways.size()), result.operations().stream().filter(o -> o.type() == OperationType.RELOCATION).count(), ratio(100 * occupied, capacity), result.violations().size(), ratio(100.0 * fast, shortCount), ratio(100.0 * result.explainedResponses(), result.rankedResponses()), putaways.size(), rejected.size(), rejected.stream().map(Operation::volumeDm3).reduce(BigDecimal.ZERO, BigDecimal::add), shortCount, result.runtimeMs(), Collections.unmodifiableMap(checkpoints));
    }
}
