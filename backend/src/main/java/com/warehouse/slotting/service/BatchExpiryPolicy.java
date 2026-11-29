package com.warehouse.slotting.service;

import com.warehouse.slotting.entity.Batch;
import java.time.LocalDate;
import java.util.Objects;

final class BatchExpiryPolicy {
    private BatchExpiryPolicy() {}

    static boolean isExpired(Batch batch, LocalDate evaluationDate) {
        Objects.requireNonNull(evaluationDate, "evaluationDate");
        return batch.getExpiryDate() != null && batch.getExpiryDate().isBefore(evaluationDate);
    }
}
