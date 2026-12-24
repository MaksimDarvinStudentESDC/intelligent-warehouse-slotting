package com.warehouse.slotting.service;

import com.warehouse.slotting.tracing.WarehouseSpan;
import com.warehouse.slotting.dto.PlacementRequest;
import com.warehouse.slotting.dto.PlacementResponse;
import com.warehouse.slotting.entity.BatchStatus;
import com.warehouse.slotting.entity.StockMovement;
import com.warehouse.slotting.exception.UseCaseException;
import com.warehouse.slotting.repository.BatchRepository;
import com.warehouse.slotting.repository.LocationRepository;
import com.warehouse.slotting.repository.StockMovementRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Objects;

@Service
public class PlacementService {
    private final BatchRepository batches;
    private final LocationRepository locations;
    private final StockMovementRepository movements;
    private final HardConstraintsService constraints;
    private final RecommendationService recommendations;
    private final ConstraintViolationService violations;
    private final Clock clock;

    public PlacementService(BatchRepository batches, LocationRepository locations,
                            StockMovementRepository movements, HardConstraintsService constraints,
                            RecommendationService recommendations, ConstraintViolationService violations, Clock clock) {
        this.batches = batches;
        this.locations = locations;
        this.movements = movements;
        this.constraints = constraints;
        this.recommendations = recommendations;
        this.violations = violations;
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @WarehouseSpan("warehouse.placement.confirm")
    @Transactional(noRollbackFor = RecordedConstraintViolation.class)
    public PlacementResponse confirm(PlacementRequest request, Long operatorId) {
        if (request == null || request.batchId() == null || request.batchId() <= 0
                || request.locationId() == null || request.locationId() <= 0
                || request.locationVersion() == null || request.locationVersion() < 0
                || (request.recommendedLocationId() != null && request.recommendedLocationId() <= 0)
                || (request.overrideReason() != null
                    && request.overrideReason().length() > PlacementRequest.MAX_OVERRIDE_REASON_LENGTH)
                || operatorId == null || operatorId <= 0) {
            throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT, "Invalid placement request");
        }
        var batch = batches.findByIdForUpdate(request.batchId())
                .orElseThrow(() -> new UseCaseException(UseCaseException.Kind.NOT_FOUND, "Batch not found"));
        if (batch.getStatus() != BatchStatus.AWAITING_PUTAWAY
                || batch.getCurrentLocation() != null || batch.getPlacedAt() != null) {
            throw conflict("BATCH_NOT_AWAITING_PUTAWAY");
        }
        var location = locations.findByIdForUpdate(request.locationId())
                .orElseThrow(() -> new UseCaseException(UseCaseException.Kind.NOT_FOUND, "Location not found"));
        if (!Objects.equals(batch.getWarehouse().getId(), location.getWarehouse().getId())) {
            throw conflict("WAREHOUSE_MISMATCH");
        }
        if (!Objects.equals(location.getVersion(), request.locationVersion())) {
            throw conflict("STALE_RECOMMENDATION");
        }
        var check = constraints.check(batch.getId(), location.getId());
        if (!check.feasible()) {
            violations.record(batch.getWarehouse().getId(), batch, location, OffsetDateTime.now(clock), check.rejectionReasons());
            throw new RecordedConstraintViolation(String.join(", ", check.rejectionReasons()));
        }
        if (BatchExpiryPolicy.isExpired(batch, LocalDate.now(clock))) {
            violations.record(batch.getWarehouse().getId(), batch, location, OffsetDateTime.now(clock), java.util.List.of("BATCH_EXPIRED"));
            throw new RecordedConstraintViolation("BATCH_EXPIRED");
        }
        String strategy = request.strategy() == null ? NearestFeasibleStrategy.KEY : request.strategy();
        var result = request.forecastDays() == null
                ? recommendations.recommend(batch.getId(), 1, strategy)
                : recommendations.recommendWithForecast(batch.getId(), 1, strategy, request.forecastDays());
        var ranked = result.recommendations();
        if (ranked.isEmpty()) {
            throw conflict("STALE_RECOMMENDATION");
        }
        Long bestLocationId = ranked.getFirst().locationId();
        if (request.recommendedLocationId() != null
                && !Objects.equals(request.recommendedLocationId(), bestLocationId)) {
            throw conflict("STALE_RECOMMENDATION");
        }
        boolean override = !Objects.equals(bestLocationId, location.getId());
        String overrideReason = null;
        if (override) {
            if (request.overrideReason() == null || request.overrideReason().isBlank()) {
                throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT,
                        "Enter a reason for placing the batch in a different location.");
            }
            overrideReason = request.overrideReason().strip();
        }
        var now = OffsetDateTime.now(clock.withZone(ZoneOffset.UTC)).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        location.occupy(batch.getVolumeDm3(), batch.getWeightKg());
        batch.placeAt(location, now);
        // Flush managed entity updates before inserting the movement audit record.
        locations.flush();
        var movement = movements.saveAndFlush(StockMovement.putaway(batch, location, operatorId, now, override, overrideReason));
        return new PlacementResponse(movement.getId(), batch.getId(), location.getId(),
                location.getCode(), "placed", location.getOccupiedVolumeDm3(),
                location.getOccupiedWeightKg(), now);
    }

    // These rejections occur before occupancy or batch changes. Commit only the report entry.
    private static final class RecordedConstraintViolation extends UseCaseException {
        private RecordedConstraintViolation(String reason) {
            super(Kind.CONFLICT, reason);
        }
    }

    private static UseCaseException conflict(String reason) {
        return new UseCaseException(UseCaseException.Kind.CONFLICT, reason);
    }
}
