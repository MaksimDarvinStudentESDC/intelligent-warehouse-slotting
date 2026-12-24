package com.warehouse.slotting.service;

import com.warehouse.slotting.tracing.WarehouseSpan;
import com.warehouse.slotting.exception.UseCaseException;
import com.warehouse.slotting.dto.ConstraintCheckResponse;
import com.warehouse.slotting.entity.*;
import com.warehouse.slotting.repository.BatchRepository;
import com.warehouse.slotting.repository.CompatibilityConflictRepository;
import com.warehouse.slotting.repository.LocationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

@Service
public class HardConstraintsService {
    private final BatchRepository batches;
    private final LocationRepository locations;
    private final CompatibilityConflictRepository compatibility;

    public HardConstraintsService(BatchRepository batches, LocationRepository locations, CompatibilityConflictRepository compatibility) {
        this.batches = batches;
        this.locations = locations;
        this.compatibility = compatibility;
    }

    @WarehouseSpan("warehouse.constraints.check")
    @Transactional(readOnly = true)
    public ConstraintCheckResponse check(Long batchId, Long locationId) {
        Batch batch = batches.findById(batchId)
                .orElseThrow(() -> new UseCaseException(UseCaseException.Kind.NOT_FOUND, "Batch not found"));
        Location location = locations.findById(locationId)
                .orElseThrow(() -> new UseCaseException(UseCaseException.Kind.NOT_FOUND, "Location not found"));
        return evaluate(batchId, batch, location, id -> {
            CompatibilityGroup group = batch.getProduct().getCompatibilityGroup();
            return group != null && compatibility.hasConflict(id, group.getId());
        });
    }

    @WarehouseSpan("warehouse.constraints.filter")
    @Transactional(readOnly = true)
    public List<Location> filterFeasible(Batch batch, List<Location> candidates) {
        if (candidates.isEmpty()) return List.of();
        CompatibilityGroup group = batch.getProduct().getCompatibilityGroup();
        Set<Long> conflicts = group == null ? Set.of() :
                compatibility.findConflictingLocationIds(batch.getProduct().getWarehouse().getId(), group.getId());
        return candidates.stream()
                .filter(location -> evaluate(batch.getId(), batch, location, conflicts::contains).feasible())
                .toList();
    }

    private ConstraintCheckResponse evaluate(Long batchId, Batch batch, Location location,
                                             Predicate<Long> hasConflict) {
        List<String> reasons = new ArrayList<>();

        if (!batch.getProduct().getWarehouse().getId().equals(location.getWarehouse().getId())) {
            reasons.add("WAREHOUSE_MISMATCH");
            return result(batchId, location, reasons);
        }
        if (batch.getStatus() != BatchStatus.AWAITING_PUTAWAY) reasons.add("BATCH_NOT_AWAITING_PUTAWAY");
        Product product = batch.getProduct();
        reasons.addAll(HardConstraintEvaluator.evaluate(Boolean.TRUE.equals(location.getIsActive()),
                location.getZoneType() == ZoneType.STORAGE,
                location.getVolumeCapacityDm3().subtract(location.getOccupiedVolumeDm3()),
                location.getMaxWeightKg().subtract(location.getOccupiedWeightKg()),
                batch.getVolumeDm3(), batch.getWeightKg(), product.getLengthMm(), product.getWidthMm(), product.getHeightMm(),
                location.getMaxLengthMm(), location.getMaxWidthMm(), location.getMaxHeightMm(), hasConflict.test(location.getId())));
        return result(batchId, location, reasons);
    }

    private static ConstraintCheckResponse result(Long batchId, Location location, List<String> reasons) {
        return new ConstraintCheckResponse(batchId, location.getId(), location.getCode(),
                reasons.isEmpty(), List.copyOf(reasons));
    }
}
