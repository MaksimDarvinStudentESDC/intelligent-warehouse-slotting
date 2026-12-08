package com.warehouse.slotting.service;

import com.warehouse.slotting.repository.LatestProductClassificationRepository.ProductClasses;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DemandForecastTest {
    @Test
    void includesZeroDaysAndCapsUplift() {
        var forecast = DemandForecast.estimate(List.of(0, 0, 0, 0, 0, 0, 0, 0, 0, 70, 0, 0, 0, 0, 70));
        assertEquals(new BigDecimal("20.0000"), forecast.dailyUnits());
        assertEquals(0.25, forecast.proximityShare().doubleValue(), 1e-12);
    }

    @Test
    void sparseHistoryFallsBackAndStableDemandHasNoUplift() {
        assertNull(DemandForecast.estimate(List.of(10, 0, 0)));
        var forecast = DemandForecast.estimate(List.of(10, 10, 10));
        assertEquals(new BigDecimal("10.0000"), forecast.dailyUnits());
        assertEquals(0.0, forecast.proximityShare().doubleValue());
    }

    @Test
    void expiresForecastAtEndOfHorizon() {
        var end = LocalDate.of(2026, 12, 7);
        var classes = new ProductClasses("C", "X", end.minusDays(6), end);
        assertFalse(classes.coversForecastDate(end, 2));
        assertTrue(classes.coversForecastDate(end.plusDays(2), 2));
        assertFalse(classes.coversForecastDate(end.plusDays(3), 2));
    }
}
