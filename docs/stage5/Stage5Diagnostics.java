import com.warehouse.slotting.entity.AccessTier;
import com.warehouse.slotting.service.WeightedScoreConfig;
import com.warehouse.slotting.experiment.generator.SyntheticDataGenerator;
import com.warehouse.slotting.experiment.metrics.KpiCalculator;
import com.warehouse.slotting.experiment.model.ExperimentConfig;
import com.warehouse.slotting.experiment.model.ScenarioDefinition;
import com.warehouse.slotting.experiment.model.SimulationResult;
import com.warehouse.slotting.experiment.model.WarehouseSnapshot;
import com.warehouse.slotting.experiment.simulation.SimulationEngine;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static com.warehouse.slotting.experiment.model.ScenarioDefinition.*;

class Stage5Diagnostics {
    record ShortLifeCohort(long count, long initiallyFast, long finallyFast) {}
    record PickDistance(double weightedDistance, long representedPicks) {
        Double metersPerPick() {
            return representedPicks == 0 ? null : weightedDistance / representedPicks;
        }
    }

    private static final double[][] WEIGHTS = {
        {.35,.25,.25,.15}, {.50,.20,.15,.15}, {.25,.45,.15,.15}, {.25,.20,.40,.15},
        {.25,.20,.15,.40}, {.25,.25,.25,.25}, {.40,.35,.15,.10}, {.30,.15,.25,.30}
    };

    record Run(String label, String strategy, ExperimentConfig config) {}

    private static List<Run> runs(String[] args, ExperimentConfig reference) {
        if (args.length == 0) {
            return SimulationEngine.STRATEGIES.stream().map(key -> new Run(key, key, reference)).toList();
        }
        var runs = new ArrayList<Run>();
        if (args[0].equals("CONFIRM")) {
            runs.add(new Run("B1", "nearest_feasible", reference));
            runs.add(new Run("B2", "pick_frequency", reference));
            runs.add(new Run("W1", "weighted_score", reference));
        }
        for (int i = 0; i < WEIGHTS.length; i++) {
            var label = "W" + i;
            if (!(args[0].equals("TUNING") || (args[0].equals("CONFIRM") && i != 1 && label.equals(args[1])))) {
                continue;
            }
            var w = WEIGHTS[i];
            var config = new ExperimentConfig(new WeightedScoreConfig(w[0], w[1], w[2], w[3], 30),
                    5, 100, 10, 30, "1.2", "1.3", "stage5-v1.3");
            runs.add(new Run(label, "weighted_score", config));
        }
        return runs;
    }

    public static void main(String[] args) {
        var generator = new SyntheticDataGenerator();
        var engine = new SimulationEngine();
        var reference = ExperimentConfig.validation("stage5-2026-12-06");
        boolean limits = args.length > 0 && args[0].equals("LIMITS");
        boolean scaleCheck = args.length > 0 && args[0].equals("SCALE");
        boolean criteria = args.length > 0 && args[0].equals("CRITERIA");
        boolean followUp = limits || scaleCheck || criteria;
        var runs = followUp ? runs(new String[]{"CONFIRM", "W1"}, reference) : runs(args, reference);
        if (limits) {
            runs = java.util.stream.IntStream.of(0, 5, 10, 25, 1000).boxed()
                    .flatMap(cap -> runsForCap(reference, cap).stream()).toList();
        }
        if (criteria) {
            runs = criteriaRuns(reference);
        }
        boolean tuning = args.length > 0 && args[0].equals("TUNING");
        int count = followUp ? 3 : tuning ? 5 : 10;
        int first = limits || criteria ? 301 : scaleCheck ? 401 : args.length == 0 ? 101 : tuning ? 1 : 201;
        var scales = scaleCheck
                ? args.length > 1 ? List.of(Scale.valueOf(args[1])) : List.of(Scale.SMALL, Scale.LARGE)
                : List.of(Scale.MEDIUM);
        int selectedSeed = scaleCheck && args.length > 2 ? Integer.parseInt(args[2]) : 0;
        if (selectedSeed != 0 && (selectedSeed < 401 || selectedSeed > 409)) {
            throw new IllegalArgumentException("Scale seed must be in 401–409");
        }
        var calculator = new KpiCalculator();
        System.out.println("type,seed,hash,strategy,kpi1,kpi2,kpi3,kpi4,si1,si2,accepted,rejected,"
                + "rejected_volume,short_life_count,checkpoints,capped_checkpoints,kpi2b,kpi1b,"
                + "weighted_pick_distance,represented_picks,kpi1b_final,weighted_pick_distance_final,relocation_distance_m,short_life_initially_fast,short_life_finally_fast"
                + (followUp ? ",scale,relocation_cap,elapsed_ms,arrivals" : ""));
        var startDate = LocalDate.parse("2026-12-06");
        for (var scale : scales) {
            runScale(args, generator, engine, runs, followUp, tuning, count, first, calculator, startDate, scale, selectedSeed);
        }
    }

    private static List<Run> criteriaRuns(ExperimentConfig reference) {
        var runs = new ArrayList<Run>();
        runs.add(new Run("W1", "weighted_score", reference));
        runs.add(criterionRun("D", new double[]{1, 0, 0, 0}, reference));

        var weights = reference.weights();
        double[] base = {weights.distanceWeight(), weights.classWeight(), weights.expiryWeight(),
                weights.utilizationWeight()};
        String[] labels = {"W1-no-distance", "W1-no-class", "W1-no-expiry", "W1-no-volume"};
        for (int omitted = 0; omitted < labels.length; omitted++) {
            double[] remaining = base.clone();
            remaining[omitted] = 0;
            double sum = java.util.Arrays.stream(remaining).sum();
            for (int index = 0; index < remaining.length; index++) {
                remaining[index] /= sum;
            }
            runs.add(criterionRun(labels[omitted], remaining, reference));
        }
        return runs;
    }

    private static Run criterionRun(String label, double[] w, ExperimentConfig reference) {
        var weights = new WeightedScoreConfig(w[0], w[1], w[2], w[3], reference.weights().expiryHorizonDays());
        var config = new ExperimentConfig(weights, reference.topN(), reference.checkpointInterval(),
                reference.maxRelocations(), reference.shortShelfLifeDays(), reference.protocolVersion(),
                reference.generatorVersion(), reference.implementationVersion());
        return new Run(label, "weighted_score", config);
    }

    private static List<Run> runsForCap(ExperimentConfig reference, int cap) {
        var config = new ExperimentConfig(reference.weights(), reference.topN(), reference.checkpointInterval(), cap,
                reference.shortShelfLifeDays(), reference.protocolVersion(), reference.generatorVersion(),
                reference.implementationVersion());
        return runs(new String[]{"CONFIRM", "W1"}, config);
    }

    private static void runScale(String[] args, SyntheticDataGenerator generator, SimulationEngine engine,
                                 List<Run> runs, boolean followUp, boolean tuning,
                                 int count, int first, KpiCalculator calculator, LocalDate startDate, Scale scale, int selectedSeed) {
        for (var type : Type.values()) {
            int firstSeed = first + type.ordinal() * count;
            for (int seed = firstSeed; seed < firstSeed + count; seed++) {
                if (selectedSeed != 0 && seed != selectedSeed) continue;
                var definition = new ScenarioDefinition(type, scale, args.length == 0 ? Purpose.VALIDATION : tuning ? Purpose.TUNING : Purpose.TEST, seed, startDate);
                var snapshot = generator.generate(definition);
                var hash = generator.datasetHash(snapshot);
                for (var run : runs) {
                    var config = run.config();
                    long start = System.nanoTime();
                    var result = engine.run(snapshot, config, run.strategy());
                    long elapsedMs = (System.nanoTime() - start) / 1_000_000;
                    var metrics = calculator.calculate(snapshot, result, config);
                    var shortLife = shortLifeCohort(snapshot, result, config);
                    var pickDistance = pickDistance(snapshot, result, false);
                    var finalPickDistance = pickDistance(snapshot, result, true);
                    if (shortLife.count() != metrics.shortLifeCount()) {
                        throw new IllegalStateException("Unexpected SI1 denominator: " + definition);
                    }
                    var meanCandidates = result.checkpoints().stream()
                            .mapToInt(SimulationResult.Checkpoint::relocationCandidates).average().orElseThrow();
                    long capped = result.checkpoints().stream()
                            .filter(c -> config.maxRelocations() > 0 && c.completedRelocations() == config.maxRelocations()).count();
                    System.out.println(String.join(",", type.name(), Integer.toString(seed), hash,
                            run.label(), String.valueOf(metrics.kpi1()), Long.toString(metrics.kpi2()),
                            String.valueOf(metrics.kpi3()), Long.toString(metrics.kpi4()), String.valueOf(metrics.si1()),
                            String.valueOf(metrics.si2()), Long.toString(metrics.accepted()), Long.toString(metrics.rejected()),
                            metrics.rejectedVolume().toPlainString(), Long.toString(metrics.shortLifeCount()),
                            Integer.toString(result.checkpoints().size()), Long.toString(capped),
                            Double.toString(meanCandidates), String.valueOf(pickDistance.metersPerPick()),
                            Double.toString(pickDistance.weightedDistance()), Long.toString(pickDistance.representedPicks()),
                            String.valueOf(finalPickDistance.metersPerPick()),
                            Double.toString(finalPickDistance.weightedDistance()),
                            Long.toString(relocationDistance(snapshot, result)),
                            Long.toString(shortLife.initiallyFast()), Long.toString(shortLife.finallyFast()))
                            + (followUp ? "," + scale + "," + config.maxRelocations() + "," + elapsedMs
                            + "," + snapshot.arrivals().size() : ""));
                }
            }
        }
    }

    private static ShortLifeCohort shortLifeCohort(WarehouseSnapshot snapshot, SimulationResult result,
                                                  ExperimentConfig config) {
        var batches = new HashMap<Long, WarehouseSnapshot.Batch>();
        snapshot.initialStock().forEach(batch -> batches.put(batch.id(), batch));
        snapshot.arrivals().forEach(batch -> batches.put(batch.id(), batch));
        var originalLocations = new HashMap<>(snapshot.initialPlacements());
        for (var operation : result.operations()) {
            if (operation.type() == SimulationResult.OperationType.PUTAWAY) {
                originalLocations.put(operation.batchId(), operation.toLocationId());
            }
        }
        var endDate = result.checkpoints().get(result.checkpoints().size() - 1).date();
        long count = 0;
        long initialFast = 0;
        long finalFast = 0;
        for (var placement : result.finalPlacements().entrySet()) {
            var batch = batches.get(placement.getKey());
            if (batch.expiryDate() == null) {
                continue;
            }
            long remainingDays = ChronoUnit.DAYS.between(endDate, batch.expiryDate());
            if (remainingDays < 0 || remainingDays >= config.shortShelfLifeDays()) {
                continue;
            }
            count++;
            var flow = snapshot.products().get(batch.productId()).outboundFlow();
            if (snapshot.locations().get(originalLocations.get(batch.id())).tierFor(flow) == AccessTier.FAST) {
                initialFast++;
            }
            if (snapshot.locations().get(placement.getValue()).tierFor(flow) == AccessTier.FAST) {
                finalFast++;
            }
        }
        return new ShortLifeCohort(count, initialFast, finalFast);
    }

    // Generator 1.2 uses Manhattan distances to anchors (0,0), (50,0), (0,50).
    private record Point(int x, int y) {
        static Point from(WarehouseSnapshot.Location location) {
            int receiving = location.distanceToReceivingM().intValueExact();
            int twiceX = 50 + receiving - location.distanceToPickingM().intValueExact();
            int twiceY = 50 + receiving - location.distanceToShippingM().intValueExact();
            if (twiceX < 10 || twiceX > 90 || twiceY < 10 || twiceY > 90
                    || twiceX % 2 != 0 || twiceY % 2 != 0 || twiceX + twiceY != 2 * receiving) {
                throw new IllegalStateException("Location distances do not match generator 1.2: " + location.id());
            }
            return new Point(twiceX / 2, twiceY / 2);
        }

        long distanceTo(Point other) {
            return Math.abs(x - other.x) + Math.abs(y - other.y);
        }
    }

    private static long relocationDistance(WarehouseSnapshot snapshot, SimulationResult result) {
        return result.operations().stream().filter(op -> op.type() == SimulationResult.OperationType.RELOCATION)
                .mapToLong(op -> Point.from(snapshot.locations().get(op.fromLocationId()))
                        .distanceTo(Point.from(snapshot.locations().get(op.toLocationId()))))
                .sum();
    }

    private static PickDistance pickDistance(WarehouseSnapshot snapshot, SimulationResult result,
                                             boolean useFinalLocation) {
        var arrivalSku = new HashMap<Long, Long>();
        snapshot.arrivals().forEach(batch -> arrivalSku.put(batch.id(), batch.productId()));
        Map<Long, List<Double>> distances = new TreeMap<>();
        for (var operation : result.operations()) {
            if (operation.type() == SimulationResult.OperationType.PUTAWAY) {
                var productId = arrivalSku.get(operation.batchId());
                var flow = snapshot.products().get(productId).outboundFlow();
                long locationId = useFinalLocation ? result.finalPlacements().get(operation.batchId())
                        : operation.toLocationId();
                double distance = snapshot.locations().get(locationId).distanceToDestination(flow).doubleValue();
                distances.computeIfAbsent(productId, ignored -> new ArrayList<>()).add(distance);
            }
        }
        var start = snapshot.definition().startDate();
        var picks = new HashMap<Long, Long>();
        for (var event : snapshot.demandHistory()) {
            if (event.quantity() > 0 && !event.date().isBefore(start.minusDays(90))
                    && event.date().isBefore(start)) {
                picks.merge(event.productId(), 1L, Long::sum);
            }
        }
        double weightedDistance = 0;
        long representedPicks = 0;
        for (var entry : distances.entrySet()) {
            long frequency = picks.getOrDefault(entry.getKey(), 0L);
            double distance = entry.getValue().stream().mapToDouble(Double::doubleValue).average().orElseThrow();
            weightedDistance += frequency * distance;
            representedPicks += frequency;
        }
        return new PickDistance(weightedDistance, representedPicks);
    }
}
