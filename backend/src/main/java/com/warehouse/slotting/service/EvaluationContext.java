package com.warehouse.slotting.service;

import java.time.LocalDate;
import java.util.Objects;

public record EvaluationContext(LocalDate evaluationDate) {
    public EvaluationContext {
        Objects.requireNonNull(evaluationDate, "evaluationDate");
    }
}
