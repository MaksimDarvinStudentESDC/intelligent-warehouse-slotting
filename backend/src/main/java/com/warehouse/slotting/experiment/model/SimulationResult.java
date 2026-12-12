package com.warehouse.slotting.experiment.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

public record SimulationResult(String strategyKey, Map<Long, Long> finalPlacements, List<Operation> operations,
                               List<Violation> violations, List<Checkpoint> checkpoints, int recommendationRequests,
                               int rankedResponses, int explainedResponses, long runtimeMs) {
    public SimulationResult {
        Objects.requireNonNull(strategyKey);
        finalPlacements = Collections.unmodifiableMap(new TreeMap<>(finalPlacements));
        operations = List.copyOf(operations);
        violations = List.copyOf(violations);
        checkpoints = List.copyOf(checkpoints);
    }

    public boolean isValid() {
        return violations.isEmpty();
    }

    public enum OperationType {PUTAWAY, RELOCATION, REJECTION}

    public record Operation(int sequence, OperationType type, long batchId, Long fromLocationId, Long toLocationId,
                            LocalDate date, BigDecimal receivingDistanceM, BigDecimal destinationDistanceM,
                            BigDecimal volumeDm3, BigDecimal weightKg, Integer checkpointNo, String reason) {
    }

    public record Violation(long batchId, Long locationId, String stage, List<String> reasons) {
        public Violation {
            reasons = List.copyOf(reasons);
        }
    }

    public record Checkpoint(int number, int processedArrivals, LocalDate date, BigDecimal occupiedVolumeDm3,
                             int relocationCandidates, int completedRelocations) {
    }
}
