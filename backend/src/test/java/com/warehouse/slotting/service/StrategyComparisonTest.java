package com.warehouse.slotting.service;

import com.warehouse.slotting.entity.*;
import com.warehouse.slotting.repository.LatestProductClassificationRepository;
import com.warehouse.slotting.repository.LatestProductClassificationRepository.ProductClasses;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Compares distinct ranking decisions on identical feasible candidates.
 * Shared ordering/limit/empty behavior is checked in the individual strategy and parity tests.
 */
class StrategyComparisonTest {
    private static final EvaluationContext CONTEXT = new EvaluationContext(java.time.LocalDate.of(2026, 11, 29));
    private NearestFeasibleStrategy nearest;
    private WeightedScoreStrategy weighted;
    private LatestProductClassificationRepository classifications;
    private Batch batch;
    private Product product;

    @BeforeEach
    void setUp() {
        nearest = new NearestFeasibleStrategy();
        classifications = mock(LatestProductClassificationRepository.class);
        var configProvider = mock(WeightedScoreConfigProvider.class);
        when(configProvider.loadDefault()).thenReturn(WeightedScoreConfig.defaults());
        weighted = new WeightedScoreStrategy(classifications, configProvider);
        batch = mock(Batch.class);
        product = mock(Product.class);
        Warehouse warehouse = mock(Warehouse.class);
        when(batch.getProduct()).thenReturn(product);
        when(product.getWarehouse()).thenReturn(warehouse);
        when(product.getOutboundFlow()).thenReturn(OutboundFlow.PICKING);
        when(batch.getVolumeDm3()).thenReturn(new BigDecimal("10"));
        when(classifications.findLatest(any(), any()))
                .thenReturn(Optional.of(new ProductClasses("C", "X")));
    }

    private static Location location(long id, String code, String picking,
                                     String shipping, String capacity, String occupied) {
        Location l = mock(Location.class);
        lenient().when(l.getId()).thenReturn(id);
        lenient().when(l.getCode()).thenReturn(code);
        lenient().when(l.getDistanceToReceivingM()).thenReturn(new BigDecimal(picking));
        lenient().when(l.getDistanceToPickingM()).thenReturn(new BigDecimal(picking));
        lenient().when(l.getDistanceToShippingM()).thenReturn(new BigDecimal(shipping));
        lenient().when(l.getVolumeCapacityDm3()).thenReturn(new BigDecimal(capacity));
        lenient().when(l.getOccupiedVolumeDm3()).thenReturn(new BigDecimal(occupied));
        return l;
    }

    @Test
    void sameFeasibleLocationsCanProduceDifferentFirstRecommendations() {
        // C-class product: intermediate distance and tighter volume fit can beat nearest.
        var a01 = location(1, "A-01", "10", "10", "100", "0"); // free 100, fit 0.1
        var a02 = location(2, "A-02", "25", "25", "10", "0");  // free 10, fit 1.0
        var a03 = location(3, "A-03", "40", "40", "100", "0");
        var candidates = List.of(a03, a02, a01);

        var nearestResults = nearest.rank(batch, candidates, 3, CONTEXT);
        var weightedResults = weighted.rank(batch, candidates, 3, CONTEXT);

        assertEquals(1L, nearestResults.getFirst().locationId());
        assertEquals(2L, weightedResults.getFirst().locationId());
        assertNotEquals(nearestResults.getFirst().locationId(), weightedResults.getFirst().locationId());
        assertTrue(weightedResults.getFirst().scoreBreakdown().total()
                > weightedResults.get(1).scoreBreakdown().total());
        assertNull(nearestResults.getFirst().scoreBreakdown());
        assertNotNull(weightedResults.getFirst().scoreBreakdown());
    }

    @Test
    void onlyWeightedStrategySwitchesToShippingDistance() {
        when(product.getOutboundFlow()).thenReturn(OutboundFlow.SHIPPING);
        var a = location(1, "A", "5", "60", "20", "0");
        var b = location(2, "B", "60", "5", "20", "0");
        var candidates = List.of(a, b);
        assertEquals(1L, nearest.rank(batch, candidates, 1, CONTEXT).getFirst().locationId());
        assertEquals(2L, weighted.rank(batch, candidates, 1, CONTEXT).getFirst().locationId());
        assertEquals(0, new BigDecimal("5").compareTo(
                weighted.rank(batch, candidates, 1, CONTEXT).getFirst().distanceMeters()));
    }
}
