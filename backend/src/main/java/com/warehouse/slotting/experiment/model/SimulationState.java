package com.warehouse.slotting.experiment.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import com.warehouse.slotting.experiment.model.WarehouseSnapshot.*;

public final class SimulationState {
    private final WarehouseSnapshot snapshot;
    private final Map<Long, Batch> batches = new TreeMap<>();
    private final Map<Long, Long> placements = new TreeMap<>();
    private final Map<Long, BigDecimal> volumes = new TreeMap<>(), weights = new TreeMap<>();
    private LocalDate evaluationDate;

    public SimulationState(WarehouseSnapshot snapshot) {
        this.snapshot = Objects.requireNonNull(snapshot);
        evaluationDate = snapshot.definition().startDate();
        for (long id : snapshot.locations().keySet()) {
            volumes.put(id, BigDecimal.ZERO);
            weights.put(id, BigDecimal.ZERO);
        }
        for (Batch b : snapshot.initialStock())
            place(b, Objects.requireNonNull(snapshot.initialPlacements().get(b.id()), "Missing initial placement"));
    }

    public void place(Batch b, long id) {
        if (placements.containsKey(b.id()) || !snapshot.products().containsKey(b.productId()))
            throw new IllegalArgumentException("Duplicate batch or unknown product");
        occupy(id, b);
        batches.put(b.id(), b);
        placements.put(b.id(), id);
    }

    public void relocate(long batchId, long target) {
        Batch b = batches.get(batchId);
        Long source = placements.get(batchId);
        if (b == null || source == null || source == target) throw new IllegalArgumentException("Invalid relocation");
        occupy(target, b);
        volumes.put(source, occupiedVolume(source).subtract(b.volumeDm3()));
        weights.put(source, occupiedWeight(source).subtract(b.weightKg()));
        placements.put(batchId, target);
    }

    private Location requireLocation(long id) {
        return Objects.requireNonNull(snapshot.locations().get(id), "Unknown location");
    }

    private void occupy(long id, Batch b) {
        Location l = requireLocation(id);
        BigDecimal v = occupiedVolume(id).add(b.volumeDm3()), w = occupiedWeight(id).add(b.weightKg());
        if (!l.active() || v.compareTo(l.volumeCapacityDm3()) > 0 || w.compareTo(l.maxWeightKg()) > 0)
            throw new IllegalStateException("Location capacity or status");
        volumes.put(id, v);
        weights.put(id, w);
    }

    public BigDecimal occupiedVolume(long id) {
        requireLocation(id);
        return volumes.get(id);
    }

    public BigDecimal occupiedWeight(long id) {
        requireLocation(id);
        return weights.get(id);
    }

    public BigDecimal freeVolume(long id) {
        return requireLocation(id).volumeCapacityDm3().subtract(occupiedVolume(id));
    }

    public BigDecimal freeWeight(long id) {
        return requireLocation(id).maxWeightKg().subtract(occupiedWeight(id));
    }

    public Long locationOf(long id) {
        return placements.get(id);
    }

    public WarehouseSnapshot snapshot() {
        return snapshot;
    }

    public Map<Long, Batch> batches() {
        return Collections.unmodifiableMap(batches);
    }

    public Map<Long, Long> placements() {
        return Collections.unmodifiableMap(placements);
    }

    public LocalDate evaluationDate() {
        return evaluationDate;
    }

    public void setEvaluationDate(LocalDate date) {
        if (date.isBefore(evaluationDate) || date.isAfter(snapshot.definition().endDate()))
            throw new IllegalArgumentException("Invalid date");
        evaluationDate = date;
    }
}
