package com.warehouse.slotting.experiment.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import com.warehouse.slotting.experiment.repository.*;
import com.warehouse.slotting.experiment.model.*;
import com.warehouse.slotting.experiment.metrics.*;
import com.warehouse.slotting.experiment.simulation.*;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.*;
import java.util.concurrent.*;

import jakarta.annotation.PreDestroy;

@Service
public class ExperimentExecutionService {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final ExperimentRepository experiments;
    private final SimulationRepository runs;
    private final TransactionTemplate tx;
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();

    public ExperimentExecutionService(ExperimentRepository e, SimulationRepository r, TransactionTemplate t) {
        experiments = e;
        runs = r;
        tx = t;
    }

    @PreDestroy
    public void stop() {
        executor.shutdownNow();
    }

    public void submit(long id, List<ExperimentService.Job> jobs, ExperimentConfig config) {
        executor.submit(() -> {
            var observations = new ArrayList<ComparisonService.Observation>();
            for (var job : jobs) {
                try {
                    runs.start(job.run());
                    var results = new SimulationEngine().runAll(job.snapshot(), config);
                    var current = new ArrayList<ComparisonService.Observation>();
                    tx.executeWithoutResult(status -> {
                        for (var result : results) {
                            var metrics = new KpiCalculator().calculate(job.snapshot(), result, config);
                            var observation = new ComparisonService.Observation(job.snapshot().definition(), result.strategyKey(), metrics);
                            try {
                                runs.save(job.run(), experiments.config(id, result.strategyKey()), job.stored(), result, metrics);
                            } catch (Exception e) {
                                throw new IllegalStateException(e);
                            }
                            current.add(observation);
                        }
                        runs.finish(job.run(), results.stream().allMatch(SimulationResult::isValid));
                    });
                    observations.addAll(current);
                } catch (Exception e) {
                    runs.fail(job.run(), e.getClass().getSimpleName());
                }
            }
            if (!jobs.isEmpty() && jobs.get(0).snapshot().definition().purpose() == ScenarioDefinition.Purpose.VALIDATION) {
                var comparison = new ComparisonService().compare(observations);
                experiments.outcome(id, comparison.outcome().name().toLowerCase(Locale.ROOT));
            }
        });
    }
}