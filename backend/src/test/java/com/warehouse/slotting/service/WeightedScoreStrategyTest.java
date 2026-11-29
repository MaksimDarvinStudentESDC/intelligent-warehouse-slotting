package com.warehouse.slotting.service;

import com.warehouse.slotting.entity.*;
import com.warehouse.slotting.repository.LatestProductClassificationRepository;
import com.warehouse.slotting.repository.LatestProductClassificationRepository.ProductClasses;
import com.warehouse.slotting.exception.UseCaseException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Pure Mockito/JUnit tests: no Spring context, Docker or PostgreSQL. */
class WeightedScoreStrategyTest {
    private static final EvaluationContext CONTEXT = new EvaluationContext(LocalDate.of(2026, 11, 29));
    private LatestProductClassificationRepository classification;
    private WeightedScoreStrategy strategy;
    private Batch batch;

    @BeforeEach
    void setUp() {
        classification = mock(LatestProductClassificationRepository.class);
        var configProvider = mock(WeightedScoreConfigProvider.class);
        when(configProvider.loadDefault()).thenReturn(WeightedScoreConfig.defaults());
        strategy = new WeightedScoreStrategy(classification, configProvider);
        Warehouse warehouse = mock(Warehouse.class);
        Product product = mock(Product.class);
        batch = mock(Batch.class);
        when(batch.getProduct()).thenReturn(product);
        when(product.getWarehouse()).thenReturn(warehouse);
        when(product.getOutboundFlow()).thenReturn(OutboundFlow.PICKING);
        when(batch.getVolumeDm3()).thenReturn(new BigDecimal("10"));
        when(classification.findLatest(any(), any())).thenReturn(Optional.of(new ProductClasses("A", "X")));
    }

    private static Location location(long id, String code, String distance, String capacity, String occupied) {
        Location location = mock(Location.class);
        when(location.getId()).thenReturn(id);
        when(location.getCode()).thenReturn(code);
        when(location.getDistanceToPickingM()).thenReturn(distance == null ? null : new BigDecimal(distance));
        when(location.getVolumeCapacityDm3()).thenReturn(capacity == null ? null : new BigDecimal(capacity));
        when(location.getOccupiedVolumeDm3()).thenReturn(occupied == null ? null : new BigDecimal(occupied));
        return location;
    }

    @Test
    void ranksCandidatesAndLimitsTopN() {
        var near = location(1, "NEAR", "10", "20", "0");
        var far = location(2, "FAR", "110", "20", "0");
        var results = strategy.rank(batch, List.of(far, near), 1, CONTEXT);
        assertEquals(1, results.size());
        assertEquals(1L, results.getFirst().locationId());
        assertEquals(1, results.getFirst().rank());
        assertNotNull(results.getFirst().scoreBreakdown());
        assertTrue(results.getFirst().scoreBreakdown().total() > 0);
    }

    @Test
    void missingClassificationAndExpiryAreReportedAsNeutral() {
        when(classification.findLatest(any(), any())).thenReturn(Optional.empty());
        var results = strategy.rank(batch, List.of(location(3, "L3", "20", "20", "0")), 5, CONTEXT);
        assertEquals(1, results.size());
        var item = results.getFirst();
        assertTrue(item.scoreBreakdown().classificationMissing());
        assertTrue(item.scoreBreakdown().expiryUnknown());
        assertEquals(0.5, item.scoreBreakdown().classification(), 1e-12);
        assertEquals(0.5, item.scoreBreakdown().expiry(), 1e-12);
        assertTrue(item.explanation().contains("classification missing"));
        assertTrue(item.explanation().contains("expiry unknown"));
    }

    @Test
    void rejectsInvalidCandidateDataInsteadOfSilentlyFiltering() {
        var missingDistance = location(1, "NO-DIST", null, "20", "0");
        var full = location(2, "FULL", "10", "20", "20");
        var missingCapacity = location(3, "NO-CAP", "15", null, "0");
        var valid = location(4, "VALID", "30", "20", "0");
        assertThrows(IllegalArgumentException.class, () -> strategy.rank(batch, List.of(missingDistance, valid), 10, CONTEXT));
        assertThrows(IllegalArgumentException.class, () -> strategy.rank(batch, List.of(full, valid), 10, CONTEXT));
        assertThrows(IllegalArgumentException.class, () -> strategy.rank(batch, List.of(missingCapacity, valid), 10, CONTEXT));
    }

    @Test
    void returnsEmptyWhenNoFeasibleLocations() {
        assertTrue(strategy.rank(batch, List.of(), 5, CONTEXT).isEmpty());

    }

    @Test
    void equalScoresUseDistanceThenIdForStableOrdering() {
        var largerId = location(9, "NINE", "20", "20", "0");
        var smallerId = location(2, "TWO", "20", "20", "0");
        var results = strategy.rank(batch, List.of(largerId, smallerId), 5, CONTEXT);
        assertEquals(List.of(2L, 9L), results.stream().map(r -> r.locationId()).toList());
        assertEquals(List.of(1, 2), results.stream().map(r -> r.rank()).toList());
        assertEquals(results, strategy.rank(batch, List.of(smallerId, largerId), 5, CONTEXT));
    }

    @Test
    void explicitEvaluationDateControlsExpiryScoreAndRejection() {
        LocalDate expiryDate = LocalDate.of(2026, 12, 30);
        when(batch.getExpiryDate()).thenReturn(expiryDate);
        var candidate = location(1, "L1", "10", "20", "0");
        Zone zone = mock(Zone.class);
        when(candidate.getZone()).thenReturn(zone);
        when(zone.getTierToPicking()).thenReturn(AccessTier.FAST);
        var candidates = List.of(candidate);
        var initialContext = new EvaluationContext(expiryDate.minusDays(30));
        var first = strategy.rank(batch, candidates, 5, initialContext);
        assertEquals(1, first.size());
        assertEquals(first, strategy.rank(batch, candidates, 5, initialContext));

        int[] remainingDays = {30, 15, 5, 0};
        double[] expectedExpiry = {0.5, 0.75, 11.0 / 12.0, 1.0};
        for (int i = 0; i < remainingDays.length; i++) {
            var context = new EvaluationContext(expiryDate.minusDays(remainingDays[i]));
            var score = strategy.rank(batch, candidates, 5, context)
                    .getFirst().scoreBreakdown();
            assertEquals(1.0, score.distance(), 1e-12);
            assertFalse(score.expiryUnknown());
            assertEquals(expectedExpiry[i], score.expiry(), 1e-12);
            assertEquals(0.25 * expectedExpiry[i], score.expiryContribution(), 1e-12);
            assertEquals(0.675 + 0.25 * expectedExpiry[i], score.total(), 1e-12);
        }

        var expiredContext = new EvaluationContext(expiryDate.plusDays(1));
        var exception = assertThrows(UseCaseException.class,
                () -> strategy.rank(batch, candidates, 5, expiredContext));
        assertEquals("Expired batch cannot be ranked", exception.getMessage());
    }

    @Test
    void pickingDistanceIsUsedInsteadOfShippingDistance() {
        var location = location(1, "PICK", "25", "20", "0");
        when(location.getDistanceToShippingM()).thenReturn(new BigDecimal("900"));
        var result = strategy.rank(batch, List.of(location), 5, CONTEXT).getFirst();
        assertEquals(0, new BigDecimal("25").compareTo(result.distanceMeters()));
        when(batch.getExpiryDate()).thenReturn(CONTEXT.evaluationDate().plusDays(5));
        Zone zone = mock(Zone.class);
        when(location.getZone()).thenReturn(zone);
        when(zone.getTierToPicking()).thenReturn(AccessTier.FAST);
        when(zone.getTierToShipping()).thenReturn(AccessTier.REMAINING);
        var picking = strategy.rank(batch, List.of(location), 5, CONTEXT).getFirst();
        assertEquals(11.0 / 12.0, picking.scoreBreakdown().expiry(), 1e-12);
        when(batch.getProduct().getOutboundFlow()).thenReturn(OutboundFlow.SHIPPING);
        var shipping = strategy.rank(batch, List.of(location), 5, CONTEXT).getFirst();
        assertEquals(0, new BigDecimal("900").compareTo(shipping.distanceMeters()));
        assertEquals(0.5, shipping.scoreBreakdown().expiry(), 1e-12);
    }
}
