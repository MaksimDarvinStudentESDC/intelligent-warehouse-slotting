package com.warehouse.slotting.experiment.dto;

import com.warehouse.slotting.experiment.model.*;

import java.time.LocalDate;

public final class ExperimentDto {
    public record Request(String name, ScenarioDefinition.Scale scale, ScenarioDefinition.Purpose purpose,
                          LocalDate startDate, String implementationVersion) {
    }

    public record Created(long id) {
    }
}