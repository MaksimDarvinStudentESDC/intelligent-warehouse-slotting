package com.warehouse.slotting.experiment.simulation;

import com.warehouse.slotting.experiment.model.*;
import com.warehouse.slotting.experiment.model.SimulationResult.*;
import com.warehouse.slotting.experiment.model.WarehouseSnapshot.*;
import com.warehouse.slotting.entity.AccessTier;

import java.util.*;
import java.time.temporal.ChronoUnit;
import java.math.BigDecimal;

public final class RelocationPolicy {
    private final SimulationAdapter adapter = new SimulationAdapter();

    private long days(SimulationState s, Batch b) {
        return b.expiryDate() == null ? Long.MAX_VALUE : ChronoUnit.DAYS.between(s.evaluationDate(), b.expiryDate());
    }

    private boolean eligible(SimulationState s, Batch b, Map<Long, SimulationAdapter.Classes> classes, ExperimentConfig c) {
        var flow = s.snapshot().products().get(b.productId()).outboundFlow();
        return days(s, b) >= 0 && (days(s, b) < c.shortShelfLifeDays() || "A".equals(classes.get(b.productId()).abc())) && s.snapshot().locations().get(s.locationOf(b.id())).tierFor(flow) != AccessTier.FAST;
    }

    private Optional<Location> target(SimulationState s, Batch b) {
        var flow = s.snapshot().products().get(b.productId()).outboundFlow();
        var groups = adapter.groups(s);
        return s.snapshot().locations().values().stream().filter(l -> l.tierFor(flow) == AccessTier.FAST && adapter.reasons(s, b, l, groups).isEmpty()).min(Comparator.comparing((Location l) -> l.distanceToDestination(flow)).thenComparingLong(Location::id));
    }

    public Checkpoint apply(SimulationState s, Map<Long, SimulationAdapter.Classes> classes, ExperimentConfig c, int number, int processed, List<Operation> operations) {
        var candidates = s.batches().values().stream().filter(b -> eligible(s, b, classes, c)).sorted(Comparator.comparingLong((Batch b) -> days(s, b) < c.shortShelfLifeDays() ? days(s, b) : Long.MAX_VALUE).thenComparingLong(Batch::id)).toList();
        int count = (int) candidates.stream().filter(b -> target(s, b).isPresent()).count(), moved = 0;
        for (var b : candidates) {
            if (moved >= c.maxRelocations()) break;
            if (!eligible(s, b, classes, c)) continue;
            var t = target(s, b);
            if (t.isEmpty()) continue;
            var l = t.get();
            long source = s.locationOf(b.id());
            s.relocate(b.id(), l.id());
            moved++;
            operations.add(new Operation(operations.size() + 1, OperationType.RELOCATION, b.id(), source, l.id(), s.evaluationDate(), null, l.distanceToDestination(s.snapshot().products().get(b.productId()).outboundFlow()), b.volumeDm3(), b.weightKg(), number, "FAST_ACCESSIBILITY"));
        }
        var occupied = s.snapshot().locations().values().stream().filter(l -> l.active() && l.zoneType() == com.warehouse.slotting.entity.ZoneType.STORAGE).map(l -> s.occupiedVolume(l.id())).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Checkpoint(number, processed, s.evaluationDate(), occupied, count, moved);
    }
}
