package com.warehouse.slotting.experiment.service;

import com.warehouse.slotting.experiment.dto.ExperimentDto.*;
import com.warehouse.slotting.experiment.model.*;
import com.warehouse.slotting.experiment.repository.*;
import com.warehouse.slotting.experiment.generator.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.util.*;

import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class ExperimentService {
    private final ExperimentRepository experiments;
    private final ScenarioRepository scenarios;
    private final SimulationRepository runs;
    private final TransactionTemplate tx;
    private final ExperimentExecutionService worker;
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();

    public ExperimentService(ExperimentRepository e, ScenarioRepository s, SimulationRepository r, TransactionTemplate t, ExperimentExecutionService w) {
        experiments = e;
        scenarios = s;
        runs = r;
        tx = t;
        worker = w;
    }

    public record Job(long run, ScenarioRepository.Stored stored, WarehouseSnapshot snapshot) {
    }

    public String encode(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public long create(Request req) {
        if (req == null || req.name() == null || req.name().isBlank() || req.name().length() > 128 || req.scale() == null || req.purpose() == null || req.purpose() == ScenarioDefinition.Purpose.TEST || req.startDate() == null || req.implementationVersion() == null || req.implementationVersion().isBlank() || req.implementationVersion().length() > 64)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid experiment request");
        var config = req.purpose() == ScenarioDefinition.Purpose.VALIDATION
                ? ExperimentConfig.validation(req.implementationVersion())
                : ExperimentConfig.defaults(req.implementationVersion());
        var generator = new SyntheticDataGenerator();
        var jobs = new ArrayList<Job>();
        long id = Objects.requireNonNull(tx.execute(status -> {
            long e = experiments.create(req.name(), config, encode(Map.of("request", req, "config", config)));
            var stored = new ArrayList<ScenarioRepository.Stored>();
            var snapshots = new ArrayList<WarehouseSnapshot>();
            for (var type : ScenarioDefinition.Type.values())
                for (long seed = req.purpose() == ScenarioDefinition.Purpose.TUNING ? 1 + type.ordinal() * 5 : 101 + type.ordinal() * 10; seed <= (req.purpose() == ScenarioDefinition.Purpose.TUNING ? 5 + type.ordinal() * 5 : 110 + type.ordinal() * 10); seed++) {
                    var snapshot = generator.generate(new ScenarioDefinition(type, req.scale(), req.purpose(), seed, req.startDate()));
                    snapshots.add(snapshot);
                    stored.add(scenarios.save(e, snapshot, encode(Map.of("definition", snapshot.definition(), "hash", generator.datasetHash(snapshot), "initialPlacements", snapshot.initialPlacements(), "realized", generator.realizedParameters(snapshot))), config.generatorVersion()));
                }
            if (req.purpose() == ScenarioDefinition.Purpose.VALIDATION) experiments.lock(e);
            for (int i = 0; i < stored.size(); i++)
                jobs.add(new Job(runs.queue(stored.get(i), config.implementationVersion()), stored.get(i), snapshots.get(i)));
            return e;
        }));
        worker.submit(id, jobs, config);
        return id;
    }

    public List<Map<String, Object>> list() {
        return experiments.list();
    }

    public Map<String, Object> status(long id) {
        return Map.of("experiment", experiments.get(id), "runs", runs.status(id));
    }

    public List<Object> results(long id) {
        experiments.get(id);
        return new ArrayList<Object>(runs.results(id));
    }

    public Object comparison(long id) {
        experiments.get(id);
        var observations = runs.results(id);
        return new com.warehouse.slotting.experiment.metrics.ComparisonService().compare(observations);
    }
}