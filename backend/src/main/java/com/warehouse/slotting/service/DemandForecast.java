package com.warehouse.slotting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

public record DemandForecast(BigDecimal dailyUnits, BigDecimal proximityShare) {
    public static final int HISTORICAL_DAYS = 7;
    public static final int MAX_HORIZON_DAYS = 90;

    static DemandForecast estimate(List<Integer> daily) {
        var recent = daily.subList(Math.max(0, daily.size() - HISTORICAL_DAYS), daily.size());
        if (recent.stream().filter(quantity -> quantity > 0).count() < 2) {
            return null;
        }
        long recentUnits = recent.stream().mapToLong(Integer::longValue).sum();
        long allUnits = daily.stream().mapToLong(Integer::longValue).sum();

        BigDecimal dailyUnits = BigDecimal.valueOf(recentUnits)
                .divide(BigDecimal.valueOf(recent.size()), 4, RoundingMode.HALF_UP);
        // Compare rates from the original counts, without rounding each rate before blending.
        BigDecimal recentRateNumerator = BigDecimal.valueOf(recentUnits).multiply(BigDecimal.valueOf(daily.size()));
        BigDecimal baselineRateNumerator = BigDecimal.valueOf(allUnits).multiply(BigDecimal.valueOf(recent.size()));
        BigDecimal proximityShare = recentRateNumerator.subtract(baselineRateNumerator)
                .max(BigDecimal.ZERO)
                .divide(baselineRateNumerator.multiply(BigDecimal.valueOf(4)), 6, RoundingMode.HALF_UP)
                .min(new BigDecimal("0.25"));
        return new DemandForecast(dailyUnits, proximityShare);
    }
}
