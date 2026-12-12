package com.warehouse.slotting.experiment.metrics;

import com.warehouse.slotting.experiment.model.ScenarioDefinition;
import com.warehouse.slotting.experiment.simulation.SimulationEngine;

import java.util.*;

public final class ComparisonService {
    public enum Outcome {ACHIEVED, PARTIALLY_ACHIEVED, NOT_ACHIEVED}

    public record Observation(ScenarioDefinition scenario, String strategy, KpiCalculator.Metrics metrics) {
    }

    public record Statistics(Double mean, Double sampleSd, int count) {
    }

    public record Comparison(Map<ScenarioDefinition.Type, Map<String, Map<String, Statistics>>> statistics,
                             Outcome outcome, boolean valid, List<String> notes) {
    }

    public Statistics summarize(List<Double> values) {
        var v = values.stream().filter(Objects::nonNull).toList();
        if (v.isEmpty()) return new Statistics(null, null, 0);
        double mean = v.stream().mapToDouble(Double::doubleValue).average().orElseThrow();
        return new Statistics(mean, v.size() < 2 ? null : Math.sqrt(v.stream().mapToDouble(x -> Math.pow(x - mean, 2)).sum() / (v.size() - 1)), v.size());
    }

    private Map<String, Double> values(KpiCalculator.Metrics m) {
        Map<String, Double> v = new LinkedHashMap<>();
        v.put("KPI1", m.kpi1());
        v.put("KPI2", (double) m.kpi2());
        v.put("KPI3", m.kpi3());
        v.put("KPI4", (double) m.kpi4());
        v.put("SI1", m.si1());
        v.put("SI2", m.si2());
        v.put("REJECTED", (double) m.rejected());
        v.put("REJECTED_VOLUME", m.rejectedVolume().doubleValue());
        v.put("ACCEPTED", (double) m.accepted());
        v.put("RUNTIME_MS", (double) m.runtimeMs());
        return v;
    }

    public Comparison compare(List<Observation> observations) {
        var rows = observations.stream().filter(o -> o.scenario().purpose() == ScenarioDefinition.Purpose.VALIDATION).toList();
        var output = new EnumMap<ScenarioDefinition.Type, Map<String, Map<String, Statistics>>>(ScenarioDefinition.Type.class);
        List<String> notes = new ArrayList<>();
        boolean valid = !rows.isEmpty(), all = true, any = false;
        var scales = rows.stream().map(o -> o.scenario().scale()).distinct().count();
        if (scales != 1 || rows.size() != 90 || rows.stream().map(o -> o.scenario().startDate()).distinct().count() != 1 || rows.stream().anyMatch(o -> !SimulationEngine.STRATEGIES.contains(o.strategy())))
            valid = false;
        for (var type : ScenarioDefinition.Type.values()) {
            Map<String, Map<String, Statistics>> group = new LinkedHashMap<>();
            output.put(type, group);
            for (String strategy : SimulationEngine.STRATEGIES) {
                var subset = rows.stream().filter(o -> o.scenario().type() == type && o.strategy().equals(strategy)).toList();
                if (subset.size() != 10 || subset.stream().map(o -> o.scenario().seed()).distinct().count() != 10 || subset.stream().anyMatch(o -> o.metrics().kpi4() != 0))
                    valid = false;
                Map<String, Statistics> stats = new LinkedHashMap<>();
                group.put(strategy, stats);
                if (!subset.isEmpty()) for (String key : values(subset.get(0).metrics()).keySet())
                    stats.put(key, summarize(subset.stream().map(o -> values(o.metrics()).get(key)).toList()));
            }
            for (String metric : List.of("KPI1", "KPI2", "KPI3", "REJECTED", "REJECTED_VOLUME", "SI1", "SI2"))
                for (String baseline : List.of("nearest_feasible", "pick_frequency")) {
                    var a = group.get("weighted_score").get(metric);
                    var b = group.get(baseline).get(metric);
                    boolean indicator = metric.equals("SI1") || metric.equals("SI2");
                    if (a == null || b == null || a.count() != 10 || b.count() != 10) {
                        all = false;
                        if (!indicator) valid = false;
                        else notes.add(type + " " + metric + " comparison unavailable for " + baseline);
                        continue;
                    }
                    boolean higherIsBetter = metric.equals("KPI3") || indicator;
                    double delta = (a.mean() - b.mean()) * (higherIsBetter ? 1 : -1);
                    boolean primary = metric.startsWith("KPI") && (!metric.equals("KPI3") || type == ScenarioDefinition.Type.S2);
                    if (delta < -1e-9) {
                        all = false;
                        notes.add(type + " " + metric + " worse than " + baseline);
                    }
                    if (primary && delta <= 1e-9) all = false;
                    if (primary && baseline.equals("nearest_feasible") && delta > 1e-9) any = true;
                }
        }
        if (!valid) notes.add("Incomplete or invalid validation set");
        return new Comparison(output, !valid ? Outcome.NOT_ACHIEVED : all ? Outcome.ACHIEVED : any ? Outcome.PARTIALLY_ACHIEVED : Outcome.NOT_ACHIEVED, valid, List.copyOf(notes));
    }
}
