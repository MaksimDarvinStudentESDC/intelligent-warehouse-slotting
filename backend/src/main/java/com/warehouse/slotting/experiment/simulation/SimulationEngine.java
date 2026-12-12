package com.warehouse.slotting.experiment.simulation;

import com.warehouse.slotting.experiment.model.*;
import com.warehouse.slotting.experiment.model.SimulationResult.*;

import java.util.*;
import java.util.concurrent.TimeUnit;

public final class SimulationEngine {
    public static final List<String> STRATEGIES = List.of("nearest_feasible", "pick_frequency", "weighted_score");
    private final SimulationAdapter adapter = new SimulationAdapter();

    public List<SimulationResult> runAll(WarehouseSnapshot snapshot, ExperimentConfig config) {
        var classes = adapter.classify(snapshot);
        return STRATEGIES.stream().map(key -> run(snapshot, config, key, classes)).toList();
    }

    public SimulationResult run(WarehouseSnapshot snapshot, ExperimentConfig config, String strategy) {
        return run(snapshot, config, strategy, adapter.classify(snapshot));
    }

    private SimulationResult run(WarehouseSnapshot snapshot, ExperimentConfig config, String strategy, Map<Long, SimulationAdapter.Classes> classes) {
        if (!STRATEGIES.contains(strategy)) throw new IllegalArgumentException("Unknown strategy");
        long start = System.nanoTime();
        var state = new SimulationState(snapshot);
        List<Operation> operations = new ArrayList<>();
        List<Violation> violations = new ArrayList<>();
        int requests = 0, ranked = 0, explained = 0;
        List<Checkpoint> checkpoints = new ArrayList<>();
        var policy = new RelocationPolicy();
        var validator = new SimulationInvariantValidator();
        violations.addAll(validator.validate(state, operations, 0));
        for (var batch : snapshot.arrivals()) {
            state.setEvaluationDate(batch.receivingDate());
            requests++;
            var groups = adapter.groups(state);
            var feasible = snapshot.locations().values().stream().filter(l -> adapter.reasons(state, batch, l, groups).isEmpty()).toList();
            var candidates = adapter.rank(strategy, state, batch, feasible, classes.get(batch.productId()), config);
            boolean valid = true;
            for (var c : candidates) {
                var reasons = adapter.reasons(state, batch, c.location(), groups);
                if (!reasons.isEmpty()) {
                    valid = false;
                    violations.add(new Violation(batch.id(), c.location().id(), "RANKING", reasons));
                }
            }
            if (!candidates.isEmpty()) {
                ranked++;
                if (candidates.stream().allMatch(c -> c.explanation() != null && !c.explanation().isBlank()))
                    explained++;
            }
            if (candidates.isEmpty() || !valid) {
                operations.add(new Operation(operations.size() + 1, OperationType.REJECTION, batch.id(), null, null, state.evaluationDate(), null, null, batch.volumeDm3(), batch.weightKg(), null, valid ? "NO_FEASIBLE_LOCATION" : "INVALID_RECOMMENDATION"));
            } else {
                var chosen = candidates.get(0);
                var loc = chosen.location();
                state.place(batch, loc.id());
                operations.add(new Operation(operations.size() + 1, OperationType.PUTAWAY, batch.id(), null, loc.id(), state.evaluationDate(), loc.distanceToReceivingM(), loc.distanceToDestination(snapshot.products().get(batch.productId()).outboundFlow()), batch.volumeDm3(), batch.weightKg(), null, chosen.explanation()));
            }
            if (requests % config.checkpointInterval() == 0 || requests == snapshot.arrivals().size()) {
                classes = adapter.classify(snapshot, state.evaluationDate());
                checkpoints.add(policy.apply(state, classes, config, checkpoints.size() + 1, requests, operations));
                violations.addAll(validator.validate(state, operations, requests));
            }
        }
        return new SimulationResult(strategy, state.placements(), operations, violations, checkpoints, requests, ranked, explained, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
    }
}
