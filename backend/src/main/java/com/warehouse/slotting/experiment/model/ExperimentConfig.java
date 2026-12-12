package com.warehouse.slotting.experiment.model;

import com.warehouse.slotting.service.WeightedScoreConfig;

import java.util.Objects;

public record ExperimentConfig(WeightedScoreConfig weights, int topN, int checkpointInterval, int maxRelocations,
                               int shortShelfLifeDays, String protocolVersion, String generatorVersion,
                               String implementationVersion) {
    public ExperimentConfig {
        Objects.requireNonNull(weights);
        Objects.requireNonNull(protocolVersion);
        Objects.requireNonNull(generatorVersion);
        Objects.requireNonNull(implementationVersion);
        if (topN <= 0 || checkpointInterval <= 0 || maxRelocations < 0 || shortShelfLifeDays <= 0)
            throw new IllegalArgumentException("Invalid experiment configuration");
    }

    public static ExperimentConfig defaults(String version) {
        return new ExperimentConfig(WeightedScoreConfig.defaults(), 5, 100, 10, 30, "1.2", "1.2", version);
    }

    public static ExperimentConfig validation(String version) {
        return new ExperimentConfig(new WeightedScoreConfig(0.50, 0.20, 0.15, 0.15, 30),
                5, 100, 10, 30, "1.2-stage5", "1.2", version);
    }
}
