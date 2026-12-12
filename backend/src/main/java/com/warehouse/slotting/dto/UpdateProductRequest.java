package com.warehouse.slotting.dto;

import com.warehouse.slotting.entity.OutboundFlow;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record UpdateProductRequest(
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
