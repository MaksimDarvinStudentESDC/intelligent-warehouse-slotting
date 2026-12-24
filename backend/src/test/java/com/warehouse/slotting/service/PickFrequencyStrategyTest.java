package com.warehouse.slotting.service;

import com.warehouse.slotting.dto.RecommendationItemResponse;
import com.warehouse.slotting.entity.*;
import com.warehouse.slotting.repository.LatestProductClassificationRepository;
import com.warehouse.slotting.repository.LatestProductClassificationRepository.ProductClasses;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// Full-order parity for every ABC class, both outbound flows, distances, ties and limits
// is exercised independently by TopNStrategyParityTest.
class PickFrequencyStrategyTest {
    private static final EvaluationContext CONTEXT = new EvaluationContext(java.time.LocalDate.of(2026, 11, 29));
    private LatestProductClassificationRepository classification;
    private PickFrequencyStrategy strategy;
    private Batch batch;
    private Product product;

    @BeforeEach void setUp() {
        classification = mock(LatestProductClassificationRepository.class);
        strategy = new PickFrequencyStrategy(classification);
        batch = mock(Batch.class);
        product = mock(Product.class);
        Warehouse warehouse = mock(Warehouse.class);
        when(batch.getProduct()).thenReturn(product);
        when(batch.getWarehouse()).thenReturn(warehouse);
        when(product.getWarehouse()).thenReturn(warehouse);
        when(product.getId()).thenReturn(1L);
        when(warehouse.getId()).thenReturn(1L);
        when(product.getOutboundFlow()).thenReturn(OutboundFlow.PICKING);
    }
    private void givenAbcClass(String abc) {
        when(classification.findLatest(1L, 1L)).thenReturn(Optional.of(new ProductClasses(abc, "X")));
    }
    private Location location(long id, AccessTier tier, int picking, int shipping) {
        Location location = mock(Location.class);
        Zone zone = mock(Zone.class);
        when(location.getId()).thenReturn(id);
        when(location.getCode()).thenReturn("ST-" + id);
        when(location.getZone()).thenReturn(zone);
        when(location.getVersion()).thenReturn(0L);
        when(zone.getTierToPicking()).thenReturn(tier);
        when(zone.getTierToShipping()).thenReturn(tier);
        when(location.getDistanceToPickingM()).thenReturn(BigDecimal.valueOf(picking));
        when(location.getDistanceToShippingM()).thenReturn(BigDecimal.valueOf(shipping));
        return location;
    }
    private List<Long> ids(List<RecommendationItemResponse> result) {
        return result.stream().map(RecommendationItemResponse::locationId).toList();
    }
    @Test void shouldFallbackWhenTargetTierIsUnavailable() {
        givenAbcClass("C");
        var result = strategy.rank(batch, List.of(location(1, AccessTier.MIDDLE, 20, 25), location(2, AccessTier.FAST, 5, 10)), 5, CONTEXT);
        assertEquals(List.of(2L, 1L), ids(result));
        assertTrue(result.getFirst().explanation().contains("fallback"));
    }
    @Test void shouldUseNeutralRankingWhenClassificationIsMissing() {
        when(classification.findLatest(1L, 1L)).thenReturn(Optional.empty());
        var result = strategy.rank(batch, List.of(location(1, AccessTier.FAST, 30, 35), location(2, AccessTier.REMAINING, 5, 10)), 5, CONTEXT);
        assertEquals(List.of(2L, 1L), ids(result));
        assertTrue(result.getFirst().explanation().contains("ABC classification missing"));
    }
    @Test void shouldRespectTopNLimitAndLoadClassificationOnce() {
        givenAbcClass("A");
        var result = strategy.rank(batch, List.of(location(3, AccessTier.FAST, 15, 20), location(2, AccessTier.FAST, 10, 15), location(1, AccessTier.FAST, 5, 10)), 2, CONTEXT);
        assertEquals(List.of(1L, 2L), ids(result));
        assertEquals(1, result.get(0).rank());
        assertEquals(2, result.get(1).rank());
        verify(classification, times(1)).findLatest(1L, 1L);
    }
    @Test void shouldReturnEmptyWithoutClassificationLookupWhenRankingIsUnnecessary() {
        assertAll("No ranking needed",
                () -> assertTrue(strategy.rank(batch, List.of(), 5, CONTEXT).isEmpty()),
                () -> assertTrue(strategy.rank(batch, List.of(mock(Location.class)), 0, CONTEXT).isEmpty()));
        verifyNoInteractions(classification);
    }
    @Test void shouldUseShippingDistanceAndShippingTier() {
        givenAbcClass("A");
        when(product.getOutboundFlow()).thenReturn(OutboundFlow.SHIPPING);
        var first = location(1, AccessTier.FAST, 5, 30);
        var second = location(2, AccessTier.MIDDLE, 20, 10);
        when(first.getZone().getTierToShipping()).thenReturn(AccessTier.MIDDLE);
        when(second.getZone().getTierToShipping()).thenReturn(AccessTier.FAST);
        var result = strategy.rank(batch, List.of(first, second), 5, CONTEXT);
        assertEquals(List.of(2L, 1L), ids(result));
        assertEquals(0, BigDecimal.TEN.compareTo(result.getFirst().distanceMeters()));
        assertTrue(result.getFirst().explanation().contains("shipping"));
    }
    @Test void shouldPreservePickFrequencyResponseContract() {
        givenAbcClass("A");
        var candidate = location(1, AccessTier.FAST, 5, 10);
        when(candidate.getVersion()).thenReturn(7L);
        var item = strategy.rank(batch, List.of(candidate), 1, CONTEXT).getFirst();
        assertEquals("pick_frequency", strategy.key());
        assertEquals(Long.valueOf(7), item.locationVersion());
        assertNull(item.scoreBreakdown());
        var explanation = item.explanation();
        for (String part : List.of("Passes hard constraints", "pick frequency baseline", "ABC class A", "target tier FAST", "location tier FAST", "target zone match", "picking"))
            assertTrue(explanation.contains(part), part);
    }
}
