package com.warehouse.slotting.dto;

import jakarta.validation.constraints.*;

import java.time.LocalDate;

public record CreateBatchRequest(
        @NotNull @Positive Long productId,
        @NotBlank @Size(max = 64) String batchCode,
        @NotNull @Positive Integer quantity,
        @NotNull LocalDate receivingDate,
        LocalDate expiryDate
) {}
