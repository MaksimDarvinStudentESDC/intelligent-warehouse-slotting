package com.warehouse.slotting.service;

import com.warehouse.slotting.dto.RecommendationItemResponse;
import com.warehouse.slotting.entity.Batch;
import com.warehouse.slotting.entity.Location;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// Limit and full-order parity are checked at multiple limits in TopNStrategyParityTest.
class NearestFeasibleStrategyTest {
    private static final EvaluationContext CONTEXT = new EvaluationContext(java.time.LocalDate.of(2026, 11, 29));
    private final NearestFeasibleStrategy strategy = new NearestFeasibleStrategy();
    private final Batch batch = mock(Batch.class);

    private static Location location(long id, String code, String receiving) {
        Location l = mock(Location.class);
        when(l.getId()).thenReturn(id);
        when(l.getCode()).thenReturn(code);
        when(l.getDistanceToReceivingM()).thenReturn(new BigDecimal(receiving));
        when(l.getVersion()).thenReturn(7L);
        return l;
    }

    @Test
    void ranksByReceivingDistanceAndPreservesResponseContract() {
        var a = location(1, "A", "20");
        var b = location(2, "ST-05", "5.5");
        when(a.getDistanceToPickingM()).thenReturn(BigDecimal.ONE);
        when(a.getDistanceToShippingM()).thenReturn(BigDecimal.ONE);
        when(b.getDistanceToPickingM()).thenReturn(BigDecimal.TEN);
        when(b.getDistanceToShippingM()).thenReturn(BigDecimal.TEN);
        var result = strategy.rank(batch, List.of(a, b), 5, CONTEXT);
        assertEquals(List.of(2L, 1L), result.stream().map(RecommendationItemResponse::locationId).toList());
        var first = result.getFirst();
        assertEquals(0, new BigDecimal("5.5").compareTo(first.distanceMeters()));
        assertEquals("nearest_feasible", strategy.key());
        assertEquals(2L, first.locationId());
        assertEquals("ST-05", first.locationCode());
        assertEquals(7L, first.locationVersion());
        assertTrue(first.explanation().contains("hard constraints"));
        assertTrue(first.explanation().contains("receiving"));
        assertNull(first.scoreBreakdown());
        assertEquals(List.of(1, 2), result.stream().map(RecommendationItemResponse::rank).toList());
        verifyNoInteractions(batch);
        verify(a, never()).getDistanceToPickingM();
        verify(a, never()).getDistanceToShippingM();
        verify(b, never()).getDistanceToPickingM();
        verify(b, never()).getDistanceToShippingM();
    }

    @Test
    void equalDistanceUsesIdNotCodeOrInputOrder() {
        var a = location(9, "A", "10.00");
        var z = location(3, "Z", "10");
        assertEquals(List.of(3L, 9L), strategy.rank(batch, List.of(a, z), 5, CONTEXT)
                .stream().map(RecommendationItemResponse::locationId).toList());
    }

    @Test
    void emptyCandidatesReturnEmptyRecommendations() {
        assertTrue(strategy.rank(batch, List.of(), 5, CONTEXT).isEmpty());
    }
}
