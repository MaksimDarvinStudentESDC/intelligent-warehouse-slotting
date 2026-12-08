package com.warehouse.slotting.service;

import java.time.LocalDate;
import java.util.Objects;

public record EvaluationContext(LocalDate evaluationDate, Integer forecastDays) {
    public EvaluationContext(LocalDate evaluationDate) {
        this(evaluationDate, null);
    }

    public EvaluationContext {
        Objects.requireNonNull(evaluationDate, "evaluationDate");
    }
}
