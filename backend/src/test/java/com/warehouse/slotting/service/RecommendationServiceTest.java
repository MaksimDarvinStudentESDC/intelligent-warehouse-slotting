package com.warehouse.slotting.service;

import com.warehouse.slotting.exception.UseCaseException;
import com.warehouse.slotting.dto.RecommendationResponse;
import com.warehouse.slotting.entity.*;
import com.warehouse.slotting.repository.BatchRepository;
import com.warehouse.slotting.repository.StrategyConfigRepository;
import com.warehouse.slotting.repository.LocationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.warehouse.slotting.repository.LatestProductClassificationRepository;
import com.warehouse.slotting.repository.LatestProductClassificationRepository.ProductClasses;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RecommendationServiceTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-29T12:00:00Z"), ZoneOffset.UTC);
    @Mock BatchRepository batches;
    @Mock LocationRepository locations;
    @Mock HardConstraintsService constraints;
    @Mock JdbcTemplate jdbc;
    @Mock StrategyConfigRepository configs;
    private RecommendationService service;

    @BeforeEach
    void setUp() {
        var configProvider = mock(WeightedScoreConfigProvider.class);
        lenient().when(configProvider.loadDefault()).thenReturn(WeightedScoreConfig.defaults());
        service = new RecommendationService(batches, locations, constraints,
                List.of(new NearestFeasibleStrategy(), new PickFrequencyStrategy(new LatestProductClassificationRepository(jdbc)), new WeightedScoreStrategy(new LatestProductClassificationRepository(jdbc), configProvider)), CLOCK, configs);
    }


    private Location location(long id, int distance, int freeVolume) {
        Location l = mock(Location.class);
        Zone zone = mock(Zone.class);

        lenient().when(l.getId()).thenReturn(id);
        lenient().when(l.getCode()).thenReturn("ST-" + id);

        lenient().when(l.getZone()).thenReturn(zone);
        lenient().when(zone.getTierToPicking())
                .thenReturn(AccessTier.FAST);
        lenient().when(zone.getTierToShipping())
                .thenReturn(AccessTier.FAST);

        lenient().when(l.getDistanceToReceivingM())
                .thenReturn(BigDecimal.valueOf(distance));
        lenient().when(l.getDistanceToPickingM())
                .thenReturn(BigDecimal.valueOf(distance));

        lenient().when(l.getVolumeCapacityDm3())
                .thenReturn(BigDecimal.valueOf(freeVolume));
        lenient().when(l.getOccupiedVolumeDm3())
                .thenReturn(BigDecimal.ZERO);

        lenient().when(l.getMaxWeightKg())
                .thenReturn(BigDecimal.valueOf(100));
        lenient().when(l.getOccupiedWeightKg())
                .thenReturn(BigDecimal.valueOf(20));

        return l;
    }


    private void setupBatch(LocalDate expiry, Location... candidateLocations) {
        Warehouse warehouse = mock(Warehouse.class);
        when(warehouse.getId()).thenReturn(1L);
        Product product = mock(Product.class);
        when(product.getWarehouse()).thenReturn(warehouse);
        lenient().when(product.getOutboundFlow()).thenReturn(OutboundFlow.PICKING);
        lenient().when(product.getId()).thenReturn(1L);
        when(product.getLengthMm()).thenReturn(300);
        when(product.getWidthMm()).thenReturn(200);
        when(product.getHeightMm()).thenReturn(100);
        Batch batch = mock(Batch.class);
        when(batch.getProduct()).thenReturn(product);
        lenient().when(batch.getExpiryDate()).thenReturn(expiry);
        lenient().when(batch.getVolumeDm3()).thenReturn(BigDecimal.TEN);
        lenient().when(batch.getWeightKg()).thenReturn(BigDecimal.valueOf(5));
        when(batches.findById(1L)).thenReturn(Optional.of(batch));
        when(locations.findPhysicallyFeasibleCandidates(
                1L, BigDecimal.TEN, BigDecimal.valueOf(5), 300, 200, 100))
                .thenReturn(List.of(candidateLocations));
        lenient().when(constraints.filterFeasible(eq(batch), anyList()))
                .thenAnswer(inv -> inv.getArgument(1));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void classification(String abc, String xyz) {
        when(jdbc.query(anyString(), any(RowMapper.class), eq(1L), eq(1L)))
                .thenReturn(List.of(new ProductClasses(abc, xyz)));
    }

    @Test
    void omittedTopNUsesConfiguredLimitForAllStrategies() {
        setupBatch(null, location(1, 10, 100), location(2, 20, 100), location(3, 30, 100));
        classification("A", "X");
        when(configs.findDefaultTopN()).thenReturn(Optional.of(2));
        for (String strategy : List.of("nearest_feasible", "pick_frequency", "weighted_score")) {
            var result = service.recommend(1L, null, strategy);
            assertEquals(2, result.recommendations().size());
            assertEquals(3, result.feasibleCount());
        }
        verify(configs, times(3)).findDefaultTopN();
    }

    @Test
    void explicitTopNBypassesConfiguration() {
        setupBatch(null, location(1, 10, 100), location(2, 20, 100));
        assertEquals(1, service.recommend(1L, 1, "nearest_feasible").recommendations().size());
        verifyNoInteractions(configs);
    }

    @Test
    void missingDefaultConfigurationFailsClearly() {
        when(configs.findDefaultTopN()).thenReturn(Optional.empty());
        assertThrows(IllegalStateException.class, () -> service.recommend(1L, null, "nearest_feasible"));
        verifyNoInteractions(batches, locations, constraints);
    }

    @Test
    void invalidConfiguredLimitFailsClearly() {
        when(configs.findDefaultTopN()).thenReturn(Optional.of(101));
        assertThrows(IllegalStateException.class, () -> service.recommend(1L, null, "nearest_feasible"));
        verifyNoInteractions(batches, locations, constraints);
    }

    @Test
    void explicitUpperBoundIsValidated() {
        assertEquals(UseCaseException.Kind.INVALID_INPUT, assertThrows(UseCaseException.class,
                () -> service.recommend(1L, 101, "nearest_feasible")).kind());
        verifyNoInteractions(configs);
    }

    @Test
    void weightedCanChooseDifferentLocationThanNearest() {
        // CX: near has D=1, far has D=.2. Far also fits volume better.
        Location near = location(1, 10, 100);  // U=.1
        Location far = location(2, 90, 10);   // U=1
        Location furthest = location(3, 110, 100);
        setupBatch(null, near, far, furthest);
        classification("C", "X");

        RecommendationResponse nearest = service.recommend(1L, 3, "nearest_feasible");
        RecommendationResponse weighted = service.recommend(1L, 3, "weighted_score");

        assertEquals(1L, nearest.recommendations().getFirst().locationId());
        assertEquals(2L, weighted.recommendations().getFirst().locationId());
        assertEquals(3, weighted.feasibleCount());
        assertNotNull(weighted.recommendations().getFirst().scoreBreakdown());
        assertTrue(weighted.recommendations().getFirst().scoreBreakdown().total() >
                weighted.recommendations().get(1).scoreBreakdown().total());
    }

    @Test
    void defaultStrategyRemainsNearestFeasible() {
        setupBatch(null, location(1, 20, 100), location(2, 10, 100));
        RecommendationResponse result = service.recommend(1L, 1);
        assertEquals("nearest_feasible", result.strategy());
        assertEquals(2L, result.recommendations().getFirst().locationId());
        assertNull(result.recommendations().getFirst().scoreBreakdown());
        verifyNoInteractions(jdbc);
    }

    @Test
    void weightedUsesNeutralClassificationWhenMissing() {
        setupBatch(null, location(1, 10, 20), location(2, 20, 20));
        when(jdbc.query(anyString(), any(RowMapper.class), eq(1L), eq(1L)))
                .thenReturn(List.<String[]>of());
        var result = service.recommend(1L, 2, "weighted_score");
        assertEquals(2, result.recommendations().size());
        result.recommendations().forEach(r -> {
            assertTrue(r.scoreBreakdown().classificationMissing());
            assertEquals(0.5, r.scoreBreakdown().classification(), 1e-12);
            assertTrue(r.scoreBreakdown().expiryUnknown());
        });
    }

    @Test
    void rejectedLocationNeverAppears() {
        Location near = location(1, 10, 20);
        Location far = location(2, 20, 20);
        setupBatch(null, near, far);
        when(constraints.filterFeasible(any(Batch.class), eq(List.of(near, far))))
                .thenReturn(List.of(far));
        classification("A", "X");
        var result = service.recommend(1L, 5, "weighted_score");
        assertEquals(1, result.feasibleCount());
        assertEquals(2L, result.recommendations().getFirst().locationId());
    }

    @Test
    void fetchesPrefilteredCandidatesAndStillAppliesSharedHardConstraints() {
        Location physicallyFeasible = location(1, 10, 20);
        Location incompatible = location(2, 20, 20);
        setupBatch(null, physicallyFeasible, incompatible);
        when(constraints.filterFeasible(any(Batch.class), eq(List.of(physicallyFeasible, incompatible))))
                .thenReturn(List.of(physicallyFeasible));

        var response = service.recommend(1L, 5, "nearest_feasible");

        assertEquals(1, response.feasibleCount());
        assertEquals(List.of(1L), response.recommendations().stream().map(r -> r.locationId()).toList());
        verify(locations).findPhysicallyFeasibleCandidates(
                1L, BigDecimal.TEN, BigDecimal.valueOf(5), 300, 200, 100);
        verify(locations, never()).findByWarehouseIdAndIsActiveTrue(anyLong());
        verify(constraints).filterFeasible(any(Batch.class), eq(List.of(physicallyFeasible, incompatible)));
    }

    @Test
    void noPhysicalCandidatesReturnsEmptyRecommendationsForAllStrategies() {
        setupBatch(null);
        for (String strategy : List.of("nearest_feasible", "pick_frequency", "weighted_score")) {
            var response = service.recommend(1L, 5, strategy);
            assertEquals(0, response.feasibleCount());
            assertTrue(response.recommendations().isEmpty());
        }
        verify(locations, times(3)).findPhysicallyFeasibleCandidates(
                1L, BigDecimal.TEN, BigDecimal.valueOf(5), 300, 200, 100);
        verify(locations, never()).findByWarehouseIdAndIsActiveTrue(anyLong());
        verifyNoInteractions(jdbc);
    }

    @Test
    void capacityIsIncludedForAllStrategies() {
        setupBatch(null, location(1, 10, 100));
        classification("A", "X");
        for (String strategy : List.of("nearest_feasible", "pick_frequency", "weighted_score")) {
            var item = service.recommend(1L, 1, strategy).recommendations().getFirst();
            assertEquals(BigDecimal.valueOf(100), item.freeVolumeDm3());
            assertEquals(BigDecimal.valueOf(80), item.freeWeightKg());
            assertEquals(BigDecimal.valueOf(90), item.remainingVolumeDm3());
            assertEquals(BigDecimal.valueOf(75), item.remainingWeightKg());
        }
    }

    @Test
    void invalidStrategyReturnsBadRequest() {
        var error = assertThrows(UseCaseException.class,
                () -> service.recommend(1L, 5, "unknown"));
        assertEquals(UseCaseException.Kind.INVALID_INPUT, error.kind());
        verifyNoInteractions(batches, locations, constraints, jdbc);
    }

    @Test
    void topNOutsideRangeReturnsBadRequest() {
        assertEquals(UseCaseException.Kind.INVALID_INPUT,
                assertThrows(UseCaseException.class,
                        () -> service.recommend(1L, 0, "weighted_score")).kind());
    }

    @Test
    void missingBatchReturnsNotFound() {
        when(batches.findById(99L)).thenReturn(Optional.empty());
        assertEquals(UseCaseException.Kind.NOT_FOUND,
                assertThrows(UseCaseException.class,
                        () -> service.recommend(99L, 5, "weighted_score")).kind());
    }

    @Test
    void expiredBatchIsRejectedForAllStrategies() {
        Batch batch = mock(Batch.class);
        when(batch.getExpiryDate()).thenReturn(LocalDate.now(CLOCK).minusDays(1));
        when(batches.findById(1L)).thenReturn(Optional.of(batch));
        for (String strategy : List.of("nearest_feasible", "pick_frequency", "weighted_score")) {
            var error = assertThrows(UseCaseException.class,
                    () -> service.recommend(1L, 5, strategy));
            assertEquals(UseCaseException.Kind.INVALID_INPUT, error.kind());
            assertEquals("Expired batch cannot be ranked", error.getMessage());
        }
        verifyNoInteractions(locations, constraints, jdbc);
    }
}
