package com.warehouse.slotting.dto;

import com.warehouse.slotting.service.WeightedScoreCalculator.ScoreBreakdown;

import java.math.BigDecimal;

public record RecommendationItemResponse(
        int rank, Long locationId, String locationCode,
        BigDecimal distanceMeters, String explanation,
        ScoreBreakdown scoreBreakdown, Long locationVersion,
        BigDecimal freeVolumeDm3, BigDecimal freeWeightKg,
        BigDecimal remainingVolumeDm3, BigDecimal remainingWeightKg) {
    public RecommendationItemResponse(int rank, Long locationId, String locationCode,
                                      BigDecimal distanceMeters, String explanation, ScoreBreakdown scoreBreakdown,
                                      Long locationVersion) {
        this(rank, locationId, locationCode, distanceMeters, explanation, scoreBreakdown,
                locationVersion, null, null, null, null);
    }
}
