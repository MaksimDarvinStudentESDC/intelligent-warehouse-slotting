package com.warehouse.slotting.service;

import com.warehouse.slotting.dto.RecommendationItemResponse;
import com.warehouse.slotting.entity.*;
import com.warehouse.slotting.experiment.generator.SyntheticDataGenerator;
import com.warehouse.slotting.experiment.model.*;
import com.warehouse.slotting.experiment.simulation.SimulationAdapter;
import com.warehouse.slotting.repository.LatestProductClassificationRepository;
import com.warehouse.slotting.repository.LatestProductClassificationRepository.ProductClasses;
import com.warehouse.slotting.repository.StrategyConfigRepository;
import com.warehouse.slotting.support.WarehouseTestDatabase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.params.provider.Arguments;

import static com.warehouse.slotting.experiment.model.ScenarioDefinition.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class SimulatorRankingParityTest {
    static Stream<Arguments> scenarios() {
        return Stream.of(OutboundFlow.values())
                .flatMap(flow -> Stream.of(true, false).map(urgent -> Arguments.of(flow, urgent)));
    }

    @ParameterizedTest
    @MethodSource("scenarios")
    void liveRankersMatchSimulatorOverTheSameFeasibleLocations(OutboundFlow flow, boolean urgent) {
        var weights = mock(WeightedScoreConfigProvider.class);
        when(weights.loadDefault()).thenReturn(ExperimentConfig.validation("stage5-2026-12-06").weights());
        assertParity(flow, urgent, weights);
    }

    @Test
    void migratedDefaultProfileMatchesFrozenSimulatorRanking() {
        try (var db = WarehouseTestDatabase.start()) {
            var repository = new StrategyConfigRepository(db.jdbc());
            var weights = new WeightedScoreConfigProvider(repository);
            var expected = ExperimentConfig.validation("stage5-2026-12-06");
            assertEquals(1L, db.jdbc().queryForObject(
                    "select count(*) from strategy_configs where is_default and frozen_at is not null", Long.class));
            assertEquals(expected.weights(), weights.loadDefault());
            assertEquals(expected.topN(), repository.findDefaultTopN().orElseThrow());
            assertParity(OutboundFlow.PICKING, true, weights);
        }
    }

    private static void assertParity(OutboundFlow flow, boolean urgent, WeightedScoreConfigProvider weights) {
        var date = LocalDate.of(2026, 12, 6);
        var snapshot = new SyntheticDataGenerator().generate(new ScenarioDefinition(
                Type.S3, Scale.MEDIUM, Purpose.VALIDATION, 121, date));
        var adapter = new SimulationAdapter();
        var state = new SimulationState(snapshot);
        var groups = adapter.groups(state);
        var config = ExperimentConfig.validation("stage5-2026-12-06");
        var classifications = mock(LatestProductClassificationRepository.class);
        List<RankingStrategy> rankers = List.of(new NearestFeasibleStrategy(),
                new PickFrequencyStrategy(classifications), new WeightedScoreStrategy(classifications, weights));

        var classified = adapter.classify(snapshot);
        var arrival = snapshot.arrivals().stream()
                .filter(b -> snapshot.products().get(b.productId()).outboundFlow() == flow)
                .filter(b -> b.expiryDate() != null && !b.expiryDate().isBefore(date)
                        && b.expiryDate().isBefore(date.plusDays(config.shortShelfLifeDays())) == urgent)
                .findFirst().orElseThrow();
        var classes = classified.get(arrival.productId());
        when(classifications.findLatest(1L, arrival.productId()))
                .thenReturn(Optional.of(new ProductClasses(classes.abc(), classes.xyz())));

        var feasible = snapshot.locations().values().stream()
                .filter(l -> adapter.reasons(state, arrival, l, groups).isEmpty()).toList();
        assertTrue(feasible.size() > config.topN());
        var liveLocations = feasible.stream().map(l -> liveLocation(l, state)).toList();
        var batch = liveBatch(arrival, flow);

        for (var ranker : rankers) {
            var simulator = adapter.rank(ranker.key(), state, arrival, feasible, classes, config).stream()
                    .map(candidate -> candidate.location().id()).toList();
            var live = ranker.rank(batch, liveLocations, config.topN(), new EvaluationContext(date)).stream()
                    .map(RecommendationItemResponse::locationId).toList();
            assertEquals(simulator, live, ranker.key() + " " + flow);
        }
    }

    private static Batch liveBatch(WarehouseSnapshot.Batch source, OutboundFlow flow) {
        var warehouse = mock(Warehouse.class);
        when(warehouse.getId()).thenReturn(1L);
        var product = mock(Product.class);
        when(product.getWarehouse()).thenReturn(warehouse);
        when(product.getId()).thenReturn(source.productId());
        when(product.getOutboundFlow()).thenReturn(flow);
        var batch = mock(Batch.class);
        when(batch.getProduct()).thenReturn(product);
        when(batch.getExpiryDate()).thenReturn(source.expiryDate());
        when(batch.getVolumeDm3()).thenReturn(source.volumeDm3());
        return batch;
    }

    private static Location liveLocation(WarehouseSnapshot.Location source, SimulationState state) {
        var zone = mock(Zone.class);
        when(zone.getTierToPicking()).thenReturn(source.tierToPicking());
        when(zone.getTierToShipping()).thenReturn(source.tierToShipping());
        var location = mock(Location.class);
        when(location.getZone()).thenReturn(zone);
        when(location.getId()).thenReturn(source.id());
        when(location.getCode()).thenReturn(source.code());
        when(location.getVersion()).thenReturn(0L);
        when(location.getDistanceToReceivingM()).thenReturn(source.distanceToReceivingM());
        when(location.getDistanceToPickingM()).thenReturn(source.distanceToPickingM());
        when(location.getDistanceToShippingM()).thenReturn(source.distanceToShippingM());
        when(location.getVolumeCapacityDm3()).thenReturn(source.volumeCapacityDm3());
        when(location.getOccupiedVolumeDm3()).thenReturn(state.occupiedVolume(source.id()));
        return location;
    }
}
