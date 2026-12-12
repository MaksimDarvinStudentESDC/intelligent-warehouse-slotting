package com.warehouse.slotting.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;

public record PlacementRequest(
        @NotNull @Positive Long batchId,
        @NotNull @Positive Long locationId,
        @NotNull @PositiveOrZero Long locationVersion,
        String strategy,
        @Positive Long recommendedLocationId,
        @Size(max = MAX_OVERRIDE_REASON_LENGTH) String overrideReason,
        @Min(1) @Max(90) Integer forecastDays
) {
    public static final int MAX_OVERRIDE_REASON_LENGTH = 500;

    public PlacementRequest(Long batchId, Long locationId, Long locationVersion) {
        this(batchId, locationId, locationVersion, null, null, null, null);
    }

    public PlacementRequest(Long batchId, Long locationId, Long locationVersion,
                            String strategy, Long recommendedLocationId, String overrideReason) {
        this(batchId, locationId, locationVersion, strategy, recommendedLocationId, overrideReason, null);
    }
}
