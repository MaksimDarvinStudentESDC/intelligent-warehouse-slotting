package com.warehouse.slotting.experiment.simulation;

import com.warehouse.slotting.experiment.model.*;
import com.warehouse.slotting.experiment.model.SimulationResult.*;
import com.warehouse.slotting.experiment.model.WarehouseSnapshot.*;
import com.warehouse.slotting.entity.ZoneType;

import java.math.BigDecimal;
import java.util.*;

public final class SimulationInvariantValidator {
    public List<Violation> validate(SimulationState state, List<Operation> operations, int processed) {
        var snapshot = state.snapshot();
        var errors = new ArrayList<Violation>();
        Map<Long, Long> expected = new HashMap<>(snapshot.initialPlacements());
        Map<Long, Batch> known = new HashMap<>();
        snapshot.initialStock().forEach(b -> known.put(b.id(), b));
        snapshot.arrivals().forEach(b -> known.put(b.id(), b));
        int arrivals = 0, seq = 0;
        for (var op : operations) {
            var b = known.get(op.batchId());
            boolean ok = op.sequence() == ++seq && b != null && b.volumeDm3().compareTo(op.volumeDm3()) == 0 && b.weightKg().compareTo(op.weightKg()) == 0;
            if (op.type() != OperationType.RELOCATION) {
                ok &= arrivals < snapshot.arrivals().size() && snapshot.arrivals().get(arrivals).id() == op.batchId();
                arrivals++;
                ok &= !expected.containsKey(op.batchId()) && op.fromLocationId() == null;
                if (op.type() == OperationType.PUTAWAY) {
                    ok &= op.toLocationId() != null;
                    expected.put(op.batchId(), op.toLocationId());
                } else ok &= op.toLocationId() == null;
            } else {
                ok &= expected.containsKey(op.batchId()) && Objects.equals(expected.get(op.batchId()), op.fromLocationId()) && op.toLocationId() != null && !Objects.equals(op.fromLocationId(), op.toLocationId());
                expected.put(op.batchId(), op.toLocationId());
            }
            if (b != null && op.type() != OperationType.REJECTION && b.expiryDate() != null && b.expiryDate().isBefore(op.date()))
                ok = false;
            if (!ok)
                errors.add(new Violation(op.batchId(), op.toLocationId(), "ACCOUNTING", List.of("INVALID_OPERATION")));
        }
        if (arrivals != processed || !expected.equals(state.placements()) || !state.batches().keySet().equals(state.placements().keySet()))
            errors.add(new Violation(0, null, "ACCOUNTING", List.of("PLACEMENT_OR_ARRIVAL_MISMATCH")));
        Map<Long, BigDecimal> volumes = new HashMap<>(), weights = new HashMap<>();
        Map<Long, Set<String>> groups = new HashMap<>();
        for (var e : state.placements().entrySet()) {
            var b = state.batches().get(e.getKey());
            var l = snapshot.locations().get(e.getValue());
            if (b == null || l == null) {
                errors.add(new Violation(e.getKey(), e.getValue(), "STATE", List.of("UNKNOWN_BATCH_OR_LOCATION")));
                continue;
            }
            var p = snapshot.products().get(b.productId());
            var reasons = new ArrayList<String>();
            if (!l.active() || l.zoneType() != ZoneType.STORAGE) reasons.add("INVALID_STORAGE");
            if (p.heightMm() > l.maxHeightMm() || !((p.lengthMm() <= l.maxLengthMm() && p.widthMm() <= l.maxWidthMm()) || (p.widthMm() <= l.maxLengthMm() && p.lengthMm() <= l.maxWidthMm())))
                reasons.add("DIMENSIONS_EXCEEDED");
            if (p.compatibilityGroup() != null) {
                var g = groups.computeIfAbsent(l.id(), k -> new HashSet<>());
                if (g.stream().anyMatch(x -> snapshot.conflicts().contains(new Conflict(x, p.compatibilityGroup()))))
                    reasons.add("INCOMPATIBLE_PRODUCTS");
                g.add(p.compatibilityGroup());
            }
            if (!reasons.isEmpty()) errors.add(new Violation(b.id(), l.id(), "STATE", reasons));
            volumes.merge(l.id(), b.volumeDm3(), BigDecimal::add);
            weights.merge(l.id(), b.weightKg(), BigDecimal::add);
        }
        for (var l : snapshot.locations().values()) {
            var v = volumes.getOrDefault(l.id(), BigDecimal.ZERO);
            var w = weights.getOrDefault(l.id(), BigDecimal.ZERO);
            if (v.compareTo(l.volumeCapacityDm3()) > 0 || w.compareTo(l.maxWeightKg()) > 0 || v.compareTo(state.occupiedVolume(l.id())) != 0 || w.compareTo(state.occupiedWeight(l.id())) != 0)
                errors.add(new Violation(0, l.id(), "STATE", List.of("CAPACITY_OR_BALANCE_MISMATCH")));
        }
        return List.copyOf(errors);
    }
}
