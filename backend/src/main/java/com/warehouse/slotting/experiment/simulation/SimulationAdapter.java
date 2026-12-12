package com.warehouse.slotting.experiment.simulation;

import com.warehouse.slotting.experiment.model.*;
import com.warehouse.slotting.experiment.model.WarehouseSnapshot.*;
import com.warehouse.slotting.entity.ZoneType;
import com.warehouse.slotting.service.*;

import java.util.*;
import java.time.temporal.ChronoUnit;

public final class SimulationAdapter {
    public record Classes(String abc, String xyz) {
    }

    public record Candidate(Location location, String explanation, WeightedScoreCalculator.ScoreBreakdown score) {
    }

    public Map<Long, Classes> classify(WarehouseSnapshot snapshot) {
        return classify(snapshot, snapshot.definition().startDate());
    }

    public Map<Long, Classes> classify(WarehouseSnapshot snapshot, java.time.LocalDate date) {
        var calculator = new ClassificationCalculator();
        Map<Long, int[]> daily = new TreeMap<>();
        snapshot.products().keySet().forEach(id -> daily.put(id, new int[90]));
        Map<Long, Long> picks = new HashMap<>();
        var start = date.minusDays(90);
        for (var e : java.util.stream.Stream.concat(snapshot.demandHistory().stream(), snapshot.futureDemand().stream()).toList()) {
            long day = ChronoUnit.DAYS.between(start, e.date());
            if (day < 0 || day >= 90) continue;
            daily.get(e.productId())[(int) day] += e.quantity();
            if (e.quantity() > 0) picks.merge(e.productId(), 1L, Long::sum);
        }
        var ids = new ArrayList<>(daily.keySet());
        ids.sort(Comparator.<Long>comparingLong(id -> picks.getOrDefault(id, 0L)).reversed().thenComparingLong(id -> id));
        long total = picks.values().stream().mapToLong(Long::longValue).sum(), before = 0;
        Map<Long, Classes> result = new TreeMap<>();
        for (long id : ids) {
            long count = picks.getOrDefault(id, 0L);
            var abc = count == 0 ? ClassificationCalculator.AbcClass.C
                    : calculator.calculateAbc(before, total, ClassificationCalculator.DEFAULT_A_SHARE,
                    ClassificationCalculator.DEFAULT_B_SHARE);
            before += count;
            var cv = calculator.calculateClassificationCv(Arrays.stream(daily.get(id)).boxed().toList());
            var xyz = calculator.calculateXyz(cv, ClassificationCalculator.X_MAX, ClassificationCalculator.Y_MAX);
            result.put(id, new Classes(abc.name(), xyz == null ? null : xyz.name()));
        }
        return Collections.unmodifiableMap(result);
    }

    public Map<Long, Set<String>> groups(SimulationState state) {
        Map<Long, Set<String>> result = new HashMap<>();
        state.placements().forEach((batch, loc) -> {
            String group = state.snapshot().products().get(state.batches().get(batch).productId()).compatibilityGroup();
            if (group != null) result.computeIfAbsent(loc, k -> new HashSet<>()).add(group);
        });
        return result;
    }

    public List<String> reasons(SimulationState state, Batch batch, Location loc, Map<Long, Set<String>> groups) {
        var product = state.snapshot().products().get(batch.productId());
        String group = product.compatibilityGroup();
        boolean conflict = group != null && groups.getOrDefault(loc.id(), Set.of()).stream().anyMatch(g -> state.snapshot().conflicts().contains(new Conflict(group, g)));
        var reasons = new ArrayList<>(HardConstraintEvaluator.evaluate(loc.active(), loc.zoneType() == ZoneType.STORAGE,
                state.freeVolume(loc.id()), state.freeWeight(loc.id()), batch.volumeDm3(), batch.weightKg(),
                product.lengthMm(), product.widthMm(), product.heightMm(), loc.maxLengthMm(), loc.maxWidthMm(), loc.maxHeightMm(), conflict));
        if (batch.expiryDate() != null && batch.expiryDate().isBefore(state.evaluationDate()))
            reasons.add("EXPIRED_BATCH");
        return reasons;
    }

    public List<Candidate> rank(String strategy, SimulationState state, Batch batch, List<Location> feasible, Classes classes, ExperimentConfig config) {
        if (feasible.isEmpty()) return List.of();
        var flow = state.snapshot().products().get(batch.productId()).outboundFlow();
        if (strategy.equals("nearest_feasible"))
            return feasible.stream().sorted(NearestFeasibleStrategy.order(Location::distanceToReceivingM, Location::id)).limit(config.topN()).map(l -> new Candidate(l, "Nearest feasible by receiving distance", null)).toList();
        if (strategy.equals("pick_frequency")) {
            var tier = PickFrequencyZoneResolver.resolveTargetTier(classes.abc());
            return feasible.stream().sorted(PickFrequencyStrategy.order((Location l) -> tier.isEmpty() || l.tierFor(flow) == tier.get() ? 0 : 1, l -> l.distanceToDestination(flow), Location::id)).limit(config.topN()).map(l -> new Candidate(l, "ABC " + classes.abc() + "; tier " + l.tierFor(flow) + "; destination distance", null)).toList();
        }
        if (!strategy.equals("weighted_score")) throw new IllegalArgumentException("Unknown strategy");
        var calculator = new WeightedScoreCalculator(config.weights());
        var bounds = WeightedScoreCalculator.bounds(feasible.stream().map(l -> l.distanceToDestination(flow)).toList());
        boolean urgent = batch.expiryDate() != null && ChronoUnit.DAYS.between(state.evaluationDate(), batch.expiryDate()) < config.weights().expiryHorizonDays();
        return feasible.stream().map(l -> new Candidate(l, "Distance, ABC/XYZ, expiry accessibility and volume fit", calculator.calculate(l.distanceToDestination(flow), bounds, classes.abc(), classes.xyz(), batch.expiryDate(), state.evaluationDate(), batch.volumeDm3(), state.freeVolume(l.id()), urgent ? l.tierFor(flow) : null)))
                .sorted(WeightedScoreStrategy.order((Candidate c) -> c.score().total(), c -> c.location().distanceToDestination(flow), c -> c.location().id())).limit(config.topN()).toList();
    }
}
