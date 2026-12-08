import com.warehouse.slotting.experiment.generator.SyntheticDataGenerator;
import com.warehouse.slotting.experiment.metrics.KpiCalculator;
import com.warehouse.slotting.experiment.model.*;
import com.warehouse.slotting.experiment.simulation.SimulationEngine;
import com.warehouse.slotting.service.WeightedScoreConfig;
import java.time.LocalDate;
import static com.warehouse.slotting.experiment.model.ScenarioDefinition.*;

class Stage5 {
    private static final double[][] WEIGHTS = {
        {.35,.25,.25,.15}, {.50,.20,.15,.15}, {.25,.45,.15,.15}, {.25,.20,.40,.15},
        {.25,.20,.15,.40}, {.25,.25,.25,.25}, {.40,.35,.15,.10}, {.30,.15,.25,.30}
    };

    public static void main(String[] args) {
        var purpose = Purpose.valueOf(args[0]);
        int selected = purpose == Purpose.VALIDATION ? 1 : 0;
        var generator = new SyntheticDataGenerator();
        var engine = new SimulationEngine();
        var calculator = new KpiCalculator();
        boolean tuning = purpose == Purpose.TUNING;
        System.out.println("type,seed,hash,strategy,kpi1,kpi2,kpi3,kpi4,si1,si2,accepted,rejected,rejected_volume,short_life_count,runtime_ms");
        for (var type : Type.values()) {
            int count = tuning ? 5 : 10;
            int first = (tuning ? 1 : 101) + type.ordinal() * count;
            for (int seed = first; seed < first + count; seed++) {
                var definition = new ScenarioDefinition(type, Scale.MEDIUM, purpose, seed, LocalDate.parse("2026-12-06"));
                var snapshot = generator.generate(definition);
                String hash = generator.datasetHash(snapshot);
                for (String strategy : SimulationEngine.STRATEGIES) {
                    int last = tuning && strategy.equals("weighted_score") ? 8 : selected + 1;
                    for (int candidate = selected; candidate < last; candidate++) {
                        var w = WEIGHTS[candidate];
                        var config = !tuning ? ExperimentConfig.validation("stage5-2026-12-06") : new ExperimentConfig(new WeightedScoreConfig(w[0],w[1],w[2],w[3],30),
                            5,100,10,30,"1.2","1.2","stage5-2026-12-06");
                        var result = engine.run(snapshot,config,strategy);
                        if (!hash.equals(generator.datasetHash(snapshot))) throw new IllegalStateException("Snapshot mutated");
                        if (!tuning && seed == first) {
                            var repeat = engine.run(generator.generate(definition),config,strategy);
                            if (!result.operations().equals(repeat.operations()) ||
                                !result.finalPlacements().equals(repeat.finalPlacements()) ||
                                !result.checkpoints().equals(repeat.checkpoints()) ||
                                !result.violations().equals(repeat.violations()) ||
                                result.recommendationRequests()!=repeat.recommendationRequests() ||
                                result.rankedResponses()!=repeat.rankedResponses() ||
                                result.explainedResponses()!=repeat.explainedResponses())
                                throw new IllegalStateException("Repeat differed: " + definition + " " + strategy);
                        }
                        var m = calculator.calculate(snapshot,result,config);
                        String label = tuning && strategy.equals("weighted_score") ? "W"+candidate : strategy;
                        System.out.println(String.join(",",type.name(),Integer.toString(seed),hash,label,
                            String.valueOf(m.kpi1()),Long.toString(m.kpi2()),String.valueOf(m.kpi3()),
                            Long.toString(m.kpi4()),String.valueOf(m.si1()),String.valueOf(m.si2()),
                            Long.toString(m.accepted()),Long.toString(m.rejected()),m.rejectedVolume().toPlainString(),
                            Long.toString(m.shortLifeCount()),Long.toString(m.runtimeMs())));
                    }
                }
            }
        }
    }
}
