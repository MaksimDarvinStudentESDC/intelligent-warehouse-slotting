package com.warehouse.slotting.service;

import com.warehouse.slotting.entity.AccessTier;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class WeightedScoreCalculatorTest {
    private final WeightedScoreCalculator calculator = new WeightedScoreCalculator();
    private final LocalDate date = LocalDate.of(2026, 11, 23);
    private static BigDecimal n(String value) { return new BigDecimal(value); }
    private final WeightedScoreCalculator.DistanceBounds bounds =
            new WeightedScoreCalculator.DistanceBounds(n("10"), n("110"));

    private WeightedScoreCalculator.ScoreBreakdown score(String abc, String xyz, LocalDate expiry,
                                                         String distance, String batch, String free) {
        return calculator.calculate(n(distance), bounds, abc, xyz, expiry, date, n(batch), n(free), AccessTier.FAST);
    }

    @Test void distanceNormalization() {
        assertEquals(1.0, score("A", "X", null, "10", "1", "2").distance(), 1e-12);
        assertEquals(0.0, score("A", "X", null, "110", "1", "2").distance(), 1e-12);
        assertEquals(0.5, score("A", "X", null, "60", "1", "2").distance(), 1e-12);
    }

    @Test void classificationAffinityUsesAbcAndXyz() {
        String[] xyz = {"X", "Y", "Z"};
        String[][] targetDistances = {{"10", "10", "10"}, {"50", "45", "40"}, {"90", "85", "80"}};
        String[] abc = {"A", "B", "C"};
        double[][] middleExpected = {{0.5, 0.4875, 0.475}, {0.9, 0.85, 0.8}, {0.76, 0.8, 0.84}};
        for (int i = 0; i < abc.length; i++) {
            for (int j = 0; j < xyz.length; j++) {
                assertEquals(1.0, score(abc[i], xyz[j], null, targetDistances[i][j], "1", "2").classification(), 1e-12);
                assertEquals(middleExpected[i][j], score(abc[i], xyz[j], null, "60", "1", "2").classification(), 1e-12);
            }
        }
        // Check every adjacent interval, including both sides of each affinity target.
        for (String aXyz : xyz) {
            for (String cXyz : xyz) {
                for (int distance = 10; distance < 110; distance++) {
                    String near = Integer.toString(distance);
                    String far = Integer.toString(distance + 1);
                    double aDelta = score("A", aXyz, null, near, "1", "2").total()
                            - score("A", aXyz, null, far, "1", "2").total();
                    double cDelta = score("C", cXyz, null, near, "1", "2").total()
                            - score("C", cXyz, null, far, "1", "2").total();
                    assertTrue(aDelta > 0);
                    assertTrue(aDelta > Math.abs(cDelta));
                }
            }
        }
        assertEquals(0.95, score("B", "Z", null, "45", "1", "2").classification(), 1e-12);
    }

    @Test void missingClassificationAndExpiryAreNeutral() {
        var s = score(null, null, null, "60", "1", "2");
        assertEquals(0.5, s.classification(), 1e-12);
        assertEquals(0.5, s.expiry(), 1e-12);
        assertTrue(s.classificationMissing());
        assertTrue(s.expiryUnknown());
    }

    @Test void expiryUrgencyUsesFixedDateAndHorizon() {
        assertEquals(1.0, score("A", "X", date, "10", "1", "2").expiry(), 1e-12);
        assertEquals(0.75, score("A", "X", date.plusDays(15), "10", "1", "2").expiry(), 1e-12);
        assertEquals(0.5, score("A", "X", date.plusDays(30), "10", "1", "2").expiry(), 1e-12);
        assertEquals(0.5, score("A", "X", date.plusDays(300), "10", "1", "2").expiry(), 1e-12);
        AccessTier[] tiers = {AccessTier.FAST, AccessTier.MIDDLE, AccessTier.REMAINING};
        double[] expected = {5.0 / 6.0, 0.625, 5.0 / 12.0};
        for (int i = 0; i < tiers.length; i++) {
            var urgent = calculator.calculate(n("30"), bounds, "A", "X", date.plusDays(5),
                    date, n("1"), n("2"), tiers[i]);
            assertEquals(expected[i], urgent.expiry(), 1e-12);
            assertEquals(0.25 * expected[i], urgent.expiryContribution(), 1e-12);
            for (LocalDate expiry : new LocalDate[]{null, date.plusDays(30), date.plusDays(60)}) {
                assertEquals(0.5, calculator.calculate(n("30"), bounds, "A", "X", expiry,
                        date, n("1"), n("2"), tiers[i]).expiry(), 1e-12);
            }
        }
    }

    @Test void volumeAndWeightedContributions() {
        var s = score("A", "X", date, "10", "1", "2");
        assertEquals(0.5, s.utilization(), 1e-12);
        assertEquals(0.35 + 0.25 + 0.25 + 0.075, s.total(), 1e-12);
        assertEquals(s.total(), s.distanceContribution() + s.classificationContribution()
                + s.expiryContribution() + s.utilizationContribution(), 1e-12);
    }

    @Test void equalDistancesScoreOne() {
        var same = new WeightedScoreCalculator.DistanceBounds(n("20"), n("20"));
        assertEquals(1.0, calculator.calculate(n("20"), same, "A", "X", null,
                date, n("1"), n("2"), AccessTier.FAST).distance(), 1e-12);
    }

    @Test void invalidInputsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> score("A", "X", date.minusDays(1), "10", "1", "2"));
        assertThrows(IllegalArgumentException.class, () -> score("Q", "X", null, "10", "1", "2"));
        assertThrows(IllegalArgumentException.class, () -> score("A", "X", null, "10", "3", "2"));
        assertThrows(IllegalArgumentException.class, () -> score("A", "X", null, "200", "1", "2"));
        assertThrows(IllegalArgumentException.class, () -> WeightedScoreCalculator.bounds(List.of()));
    }

    @Test void boundsUseAllCandidateDistances() {
        var b = WeightedScoreCalculator.bounds(List.of(n("20"), n("80"), n("5")));
        assertEquals(0, b.min().compareTo(n("5")));
        assertEquals(0, b.max().compareTo(n("80")));
    }
}
