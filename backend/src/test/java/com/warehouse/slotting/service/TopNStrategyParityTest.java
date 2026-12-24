package com.warehouse.slotting.service;

import com.warehouse.slotting.dto.RecommendationItemResponse;
import com.warehouse.slotting.entity.*;
import com.warehouse.slotting.repository.LatestProductClassificationRepository;
import com.warehouse.slotting.repository.LatestProductClassificationRepository.ProductClasses;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TopNStrategyParityTest {
    private static final LocalDate DATE = LocalDate.of(2026, 12, 6);
    private static final EvaluationContext CONTEXT = new EvaluationContext(DATE);
    private static final List<Integer> LIMITS = List.of(1, 2, 5, 100, 150);
    private static final WeightedScoreConfig CONFIG = new WeightedScoreConfig(0.50, 0.20, 0.15, 0.15, 30);

    private static List<Location> candidates() {
        var candidates = new ArrayList<Location>();
        // Repeated patterns produce exact ties across the Top-N boundary.
        for (long id = 1; id <= 112; id++) {
            int p = (int) ((id - 1) % 12);
            var zone = mock(Zone.class);
            when(zone.getTierToPicking()).thenReturn(AccessTier.values()[p % 3]);
            when(zone.getTierToShipping()).thenReturn(AccessTier.values()[(p + 1) % 3]);
            var location = mock(Location.class);
            when(location.getId()).thenReturn(id);
            when(location.getCode()).thenReturn("TEST-" + id);
            when(location.getVersion()).thenReturn(id % 7);
            when(location.getDistanceToReceivingM()).thenReturn(BigDecimal.valueOf(1 + p % 4));
            when(location.getDistanceToPickingM()).thenReturn(BigDecimal.valueOf(1 + p % 6));
            when(location.getDistanceToShippingM()).thenReturn(BigDecimal.valueOf(1 + (p * 5) % 7));
            when(location.getZone()).thenReturn(zone);
            when(location.getVolumeCapacityDm3()).thenReturn(BigDecimal.valueOf(30 + 10 * (p % 4)));
            when(location.getOccupiedVolumeDm3()).thenReturn(BigDecimal.valueOf(5 * (p % 3)));
            candidates.add(location);
        }
        Collections.shuffle(candidates, new Random(909));
        return List.copyOf(candidates);
    }

    private static Batch batch(OutboundFlow flow, LocalDate expiry) {
        var warehouse = mock(Warehouse.class);
        when(warehouse.getId()).thenReturn(1L);
        var product = mock(Product.class);
        when(product.getWarehouse()).thenReturn(warehouse);
        when(product.getId()).thenReturn(2L);
        when(product.getOutboundFlow()).thenReturn(flow);
        var batch = mock(Batch.class);
        when(batch.getProduct()).thenReturn(product);
        when(batch.getExpiryDate()).thenReturn(expiry);
        when(batch.getVolumeDm3()).thenReturn(BigDecimal.TEN);
        return batch;
    }

    private static BigDecimal distance(Location location, OutboundFlow flow) {
        return flow == OutboundFlow.SHIPPING
                ? location.getDistanceToShippingM() : location.getDistanceToPickingM();
    }

    private static AccessTier tier(Location location, OutboundFlow flow) {
        return flow == OutboundFlow.SHIPPING
                ? location.getZone().getTierToShipping() : location.getZone().getTierToPicking();
    }

    private static AccessTier target(String abc) {
        if (abc == null) return null;
        return switch (abc) {
            case "A" -> AccessTier.FAST;
            case "B" -> AccessTier.MIDDLE;
            case "C" -> AccessTier.REMAINING;
            default -> throw new AssertionError(abc);
        };
    }

    private static List<Long> ids(List<RecommendationItemResponse> rows) {
        return rows.stream().map(RecommendationItemResponse::locationId).toList();
    }

    private static void assertRows(List<Location> expected, List<RecommendationItemResponse> actual,
                                   OutboundFlow flow, boolean nearest) {
        assertEquals(expected.stream().map(Location::getId).toList(), ids(actual));
        assertEquals(IntStream.rangeClosed(1, actual.size()).boxed().toList(),
                actual.stream().map(RecommendationItemResponse::rank).toList());
        for (int i = 0; i < actual.size(); i++) {
            var l = expected.get(i);
            var r = actual.get(i);
            assertEquals(l.getCode(), r.locationCode());
            assertEquals(l.getVersion(), r.locationVersion());
            assertEquals(nearest ? l.getDistanceToReceivingM() : distance(l, flow), r.distanceMeters());
            assertNotNull(r.explanation());
            assertFalse(r.explanation().isBlank());
        }
    }

    @Test
    void nearestFeasibleMatchesIndependentFullSortIncludingTiesAndVersions() {
        var candidates = candidates();
        var strategy = new NearestFeasibleStrategy();
        var batch = mock(Batch.class);
        var expected = candidates.stream()
                .sorted(Comparator.comparing(Location::getDistanceToReceivingM)
                        .thenComparingLong(Location::getId)).toList();
        var full = strategy.rank(batch, candidates, candidates.size(), CONTEXT);
        for (int limit : LIMITS) {
            var result = strategy.rank(batch, candidates, limit, CONTEXT);
            var prefix = expected.subList(0, Math.min(limit, expected.size()));
            assertRows(prefix, result, OutboundFlow.PICKING, true);
            assertEquals(full.subList(0, prefix.size()), result);
            assertTrue(result.stream().allMatch(r -> r.scoreBreakdown() == null));
        }
        verifyNoInteractions(batch);
    }

    @Test
    void pickFrequencyMatchesIndependentFullSortForAllAbcClassesAndFlows() {
        var candidates = candidates();
        var classification = mock(LatestProductClassificationRepository.class);
        var strategy = new PickFrequencyStrategy(classification);
        for (var flow : OutboundFlow.values()) {
            var batch = batch(flow, null);
            // Optional.empty is the existing missing-classification policy.
            for (String abc : new String[]{"A", "B", "C", null}) {
                when(classification.findLatest(1L, 2L)).thenReturn(
                        abc == null ? Optional.empty() : Optional.of(new ProductClasses(abc, "X")));
                var target = target(abc);
                var expected = candidates.stream()
                        .sorted(Comparator.<Location>comparingInt(l -> target == null || tier(l, flow) == target ? 0 : 1)
                                .thenComparing(l -> distance(l, flow)).thenComparingLong(Location::getId))
                        .toList();
                var full = strategy.rank(batch, candidates, candidates.size(), CONTEXT);
                for (int limit : LIMITS) {
                    var prefix = expected.subList(0, Math.min(limit, expected.size()));
                    var result = strategy.rank(batch, candidates, limit, CONTEXT);
                    assertRows(prefix, result, flow, false);
                    assertEquals(full.subList(0, prefix.size()), result);
                    assertTrue(result.stream().allMatch(r -> r.scoreBreakdown() == null));
                }
            }
        }
    }

    private record Scored(Location location, WeightedScoreCalculator.ScoreBreakdown score) {}

    @Test
    void weightedScoreMatchesIndependentFullSortAndAllFactorValues() {
        var candidates = candidates();
        var classification = mock(LatestProductClassificationRepository.class);
        var provider = mock(WeightedScoreConfigProvider.class);
        when(provider.loadDefault()).thenReturn(CONFIG);
        var strategy = new WeightedScoreStrategy(classification, provider);
        for (var flow : OutboundFlow.values()) {
            // Cover unknown expiry, urgent expiry, non-urgent expiry and unknown classification.
            for (var scenario : List.of(
                    new WeightedScenario("A", "X", DATE.plusDays(2), false),
                    new WeightedScenario("B", "Y", DATE.plusDays(60), false),
                    new WeightedScenario("C", "Z", null, false),
                    new WeightedScenario(null, null, DATE.plusDays(2), false),
                    new WeightedScenario("B", "Z", DATE.plusDays(2), true))) {
                var batch = batch(flow, scenario.expiry());
                var context = scenario.forecast() ? new EvaluationContext(DATE, 7) : CONTEXT;
                var classes = scenario.abc() == null ? Optional.<ProductClasses>empty()
                        : Optional.of(new ProductClasses(scenario.abc(), scenario.xyz(), DATE.minusDays(14), DATE.minusDays(1)));
                when(classification.findLatest(1L, 2L)).thenReturn(classes);
                // 7 zero days followed by 7 positive days gives a proximity share of 0.25.
                var daily = IntStream.range(0, 14).map(i -> i < 7 ? 0 : 100).boxed().toList();
                when(classification.dailyQuantities(2L, DATE.minusDays(14), DATE.minusDays(1))).thenReturn(daily);
                double share = scenario.forecast() ? 0.25 : 0.0;
                var bounds = WeightedScoreCalculator.bounds(
                        candidates.stream().map(l -> distance(l, flow)).toList());
                var calculator = new WeightedScoreCalculator(CONFIG);
                boolean urgent = scenario.expiry() != null && scenario.expiry().isBefore(DATE.plusDays(CONFIG.expiryHorizonDays()));
                var expected = candidates.stream()
                        .map(l -> new Scored(l, calculator.calculate(distance(l, flow), bounds,
                                scenario.abc(), scenario.xyz(), scenario.expiry(), DATE,
                                BigDecimal.TEN, l.getVolumeCapacityDm3().subtract(l.getOccupiedVolumeDm3()),
                                urgent ? tier(l, flow) : null, share)))
                        .sorted(Comparator.<Scored>comparingDouble(s -> s.score().total()).reversed()
                                .thenComparing(s -> distance(s.location(), flow))
                                .thenComparingLong(s -> s.location().getId()))
                        .toList();
                var full = strategy.rank(batch, candidates, candidates.size(), context);
                for (int limit : LIMITS) {
                    var prefix = expected.subList(0, Math.min(limit, expected.size()));
                    var result = strategy.rank(batch, candidates, limit, context);
                    assertRows(prefix.stream().map(Scored::location).toList(), result, flow, false);
                    assertEquals(prefix.stream().map(Scored::score).toList(),
                            result.stream().map(RecommendationItemResponse::scoreBreakdown).toList());
                    assertEquals(full.subList(0, prefix.size()), result);
                    if (scenario.forecast()) {
                        assertTrue(result.stream().allMatch(r -> r.explanation().contains("forecast favors proximity")));
                    }
                }
            }
        }
    }

    private record WeightedScenario(String abc, String xyz, LocalDate expiry, boolean forecast) {}
}
