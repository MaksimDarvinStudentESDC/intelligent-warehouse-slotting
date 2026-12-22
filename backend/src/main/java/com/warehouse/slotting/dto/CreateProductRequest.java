package com.warehouse.slotting.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

import com.warehouse.slotting.entity.OutboundFlow;

public record CreateProductRequest(
        @NotNull @Positive Long warehouseId,
        @NotBlank @Size(max = 64) String sku,
        @NotBlank @Size(max = 255) String name,
        @NotNull @Positive Integer lengthMm,
        @NotNull @Positive Integer widthMm,
        @NotNull @Positive Integer heightMm,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 7, fraction = 3)
        BigDecimal unitWeightKg,
        @Positive Long compatibilityGroupId,
        @Positive Integer shelfLifeDays,
        @NotNull OutboundFlow outboundFlow
) {}
