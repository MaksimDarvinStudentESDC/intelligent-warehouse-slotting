package com.warehouse.slotting.service;

import com.warehouse.slotting.WarehouseSlottingApplication;
import com.warehouse.slotting.dto.RecommendationItemResponse;
import com.warehouse.slotting.dto.RecommendationResponse;
import com.warehouse.slotting.entity.Batch;
import com.warehouse.slotting.entity.Location;
import com.warehouse.slotting.repository.BatchRepository;
import com.warehouse.slotting.repository.LocationRepository;
import com.warehouse.slotting.support.WarehouseTestDatabase;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RecommendationCandidatePostgresTest {
    private static final EvaluationContext CONTEXT = new EvaluationContext(LocalDate.of(2026, 12, 6));
    private static final List<String> STRATEGIES = List.of("nearest_feasible", "pick_frequency", "weighted_score");

    private WarehouseTestDatabase db;
    private ConfigurableApplicationContext app;
    private JdbcTemplate jdbc;
    private TransactionTemplate tx;
    private LocationRepository locations;
    private BatchRepository batches;
    private HardConstraintsService constraints;
    private RecommendationService recommendations;

    private long warehouse, exact, rotated, occupiedExact, stockA, stockB;
    private long batchA, batchB, batchWithoutGroup, oversizedBatch, placedBatch;

    @BeforeAll
    void setUp() {
        db = WarehouseTestDatabase.start();
        try {
            byte[] key = new byte[32];
            new SecureRandom().nextBytes(key);
            app = new SpringApplicationBuilder(WarehouseSlottingApplication.class)
                    .initializers(context -> context.getBeanFactory()
                            .registerSingleton("dataSource", db.jdbc().getDataSource()))
                    .run("--server.port=0", "--spring.flyway.enabled=false",
                            "--app.jwt.secret=" + Base64.getEncoder().encodeToString(key));

            jdbc = db.jdbc();
            tx = new TransactionTemplate(app.getBean(PlatformTransactionManager.class));
            tx.setReadOnly(true);
            locations = app.getBean(LocationRepository.class);
            batches = app.getBean(BatchRepository.class);
            constraints = app.getBean(HardConstraintsService.class);
            recommendations = app.getBean(RecommendationService.class);
            seed();
        } catch (RuntimeException | Error failure) {
            tearDown();
            throw failure;
        }
    }

    @AfterAll
    void tearDown() {
        try {
            if (app != null) {
                app.close();
                app = null;
            }
        } finally {
            if (db != null) {
                db.close();
                db = null;
            }
        }
    }

    @Test
    void postgresPrefilterRespectsExactCapacityRotationActivityAndWarehouse() {
        tx.executeWithoutResult(status -> {
            List<Location> physical = physicalCandidates(batches.findById(batchA).orElseThrow());

            // Both the count and exact IDs matter: no feasible boundary case may be lost.
            assertEquals(5, physical.size());
            assertEquals(Set.of(exact, rotated, occupiedExact, stockA, stockB), ids(physical));
            var persistence = app.getBean(EntityManagerFactory.class).getPersistenceUnitUtil();
            assertTrue(physical.stream().allMatch(l -> persistence.isLoaded(l, "zone")),
                    "zone must be fetched with the location");
            assertTrue(locations.findByWarehouseIdAndIsActiveTrue(warehouse).size() > physical.size());
        });
    }

    @Test
    void javaCompatibilityAndFeasibilityMatchTheUnfilteredReferenceForAllGroups() {
        tx.executeWithoutResult(status -> {
            assertFeasibleIds(batchA, Set.of(exact, rotated, occupiedExact, stockA));
            assertFeasibleIds(batchB, Set.of(exact, rotated, occupiedExact, stockB));
            assertFeasibleIds(batchWithoutGroup, Set.of(exact, rotated, occupiedExact, stockA, stockB));
        });
    }

    @Test
    void allStrategiesReturnIdenticalRankingsScoresCountsAndCapacityDetails() {
        for (long batchId : List.of(batchA, batchB, batchWithoutGroup)) {
            for (String strategy : STRATEGIES) {
                for (int limit : List.of(1, 5, 100)) {
                    var expected = tx.execute(status -> referenceRecommendation(batchId, limit, strategy));
                    var actual = recommendations.recommend(batchId, limit, strategy, CONTEXT);
                    assertEquals(expected, actual, "batch=" + batchId + ", strategy=" + strategy + ", topN=" + limit);
                }
            }
        }
    }

    @Test
    void emptyPhysicalSetAndAlreadyPlacedBatchDoNotProduceRecommendations() {
        tx.executeWithoutResult(status -> {
            assertTrue(physicalCandidates(batches.findById(oversizedBatch).orElseThrow()).isEmpty());
            assertFeasibleIds(oversizedBatch, Set.of());
            assertFeasibleIds(placedBatch, Set.of());
        });
        for (long batchId : List.of(oversizedBatch, placedBatch)) {
            for (String strategy : STRATEGIES) {
                var response = recommendations.recommend(batchId, 5, strategy, CONTEXT);
                assertEquals(0, response.feasibleCount());
                assertTrue(response.recommendations().isEmpty());
            }
        }
    }

    private List<Location> physicalCandidates(Batch batch) {
        var product = batch.getProduct();
        return locations.findPhysicallyFeasibleCandidates(product.getWarehouse().getId(),
                batch.getVolumeDm3(), batch.getWeightKg(),
                product.getLengthMm(), product.getWidthMm(), product.getHeightMm());
    }

    private static Set<Long> ids(List<Location> source) {
        return source.stream().map(Location::getId).collect(Collectors.toSet());
    }

    private void assertFeasibleIds(long batchId, Set<Long> expected) {
        Batch batch = batches.findById(batchId).orElseThrow();
        List<Location> all = locations.findByWarehouseIdAndIsActiveTrue(warehouse);
        List<Location> reference = constraints.filterFeasible(batch, all);
        List<Location> optimized = constraints.filterFeasible(batch, physicalCandidates(batch));
        assertEquals(expected, ids(reference));
        assertEquals(reference.size(), optimized.size());
        assertEquals(expected, ids(optimized));
    }

    // Reconstruct the previous recommendation path (load all active locations, then
    // filter in Java), using the same stage-1 rankers and evaluation date.
    private RecommendationResponse referenceRecommendation(long batchId, int limit, String strategy) {
        Batch batch = batches.findById(batchId).orElseThrow();
        List<Location> feasible = constraints.filterFeasible(batch,
                locations.findByWarehouseIdAndIsActiveTrue(warehouse));
        Map<Long, Location> byId = feasible.stream()
                .collect(Collectors.toMap(Location::getId, Function.identity()));
        RankingStrategy ranker = app.getBeansOfType(RankingStrategy.class).values().stream()
                .filter(s -> s.key().equals(strategy)).findFirst().orElseThrow();

        var items = ranker.rank(batch, feasible, limit, CONTEXT).stream().map(item -> {
            Location location = byId.get(item.locationId());
            BigDecimal freeVolume = location.getVolumeCapacityDm3().subtract(location.getOccupiedVolumeDm3());
            BigDecimal freeWeight = location.getMaxWeightKg().subtract(location.getOccupiedWeightKg());
            return new RecommendationItemResponse(item.rank(), item.locationId(), item.locationCode(),
                    item.distanceMeters(), item.explanation(), item.scoreBreakdown(), item.locationVersion(),
                    freeVolume, freeWeight, freeVolume.subtract(batch.getVolumeDm3()),
                    freeWeight.subtract(batch.getWeightKg()));
        }).toList();

        return new RecommendationResponse(batchId, strategy, feasible.size(), items);
    }

    private void seed() {
        warehouse = db.warehouse("Candidate prefilter");
        long otherWarehouse = jdbc.queryForObject("""
                insert into warehouses (name, kind) values ('Other warehouse', 'simulation') returning id
                """, Long.class);
        long zone = zone(warehouse, "FAST", "fast");
        long slowZone = zone(warehouse, "REMAINING", "remaining");
        long otherZone = zone(otherWarehouse, "OTHER", "fast");
        long groupA = group("A");
        long groupB = group("B");
        jdbc.update("insert into compat_conflicts (warehouse_id, group_a_id, group_b_id) values (?, ?, ?)",
                warehouse, Math.min(groupA, groupB), Math.max(groupA, groupB));

        // Required batch: 12.000 dm³, 5.000 kg, unit 300 x 200 x 100 mm.
        exact = location(warehouse, zone, "EXACT", "12", "5", 300, 200, 100, "0", "0", true, 10);
        rotated = location(warehouse, zone, "ROTATED", "12", "5", 200, 300, 100, "0", "0", true, 10);
        location(warehouse, zone, "VOLUME-SHORT", "11.999", "5", 300, 200, 100, "0", "0", true, 4);
        location(warehouse, zone, "WEIGHT-SHORT", "12", "4.999", 300, 200, 100, "0", "0", true, 5);
        location(warehouse, zone, "HEIGHT-SHORT", "12", "5", 300, 200, 99, "0", "0", true, 6);
        location(warehouse, zone, "WIDTH-LENGTH-SHORT", "12", "5", 299, 199, 100, "0", "0", true, 7);
        // Turning the item upright is not permitted.
        location(warehouse, zone, "VERTICAL-ONLY", "12", "5", 300, 100, 200, "0", "0", true, 8);
        location(warehouse, zone, "INACTIVE", "12", "5", 300, 200, 100, "0", "0", false, 9);
        location(otherWarehouse, otherZone, "FOREIGN", "12", "5", 300, 200, 100, "0", "0", true, 1);

        occupiedExact = location(warehouse, slowZone, "OCCUPIED-EXACT", "20", "8",
                300, 200, 200, "8", "3", true, 30);
        long occupiedVolumeShort = location(warehouse, zone, "OCC-VOL-SHORT", "19.999", "8",
                300, 200, 200, "8", "3", true, 11);
        long occupiedWeightShort = location(warehouse, zone, "OCC-WGT-SHORT", "20", "7.999",
                300, 200, 200, "8", "3", true, 12);
        long neutralStock = product("STOCK-NEUTRAL", 200, 200, 200, "8", "3", null);
        placedBatch = placed("ON-EXACT", neutralStock, occupiedExact, "8", "3");
        placed("ON-VOL-SHORT", neutralStock, occupiedVolumeShort, "8", "3");
        placed("ON-WGT-SHORT", neutralStock, occupiedWeightShort, "8", "3");

        stockA = location(warehouse, zone, "STOCK-A", "20", "8",
                300, 300, 100, "1", "1", true, 15);
        stockB = location(warehouse, slowZone, "STOCK-B", "20", "8",
                300, 300, 100, "1", "1", true, 25);
        placed("ON-A", product("STOCK-PROD-A", 100, 100, 100, "1", "1", groupA), stockA, "1", "1");
        placed("ON-B", product("STOCK-PROD-B", 100, 100, 100, "1", "1", groupB), stockB, "1", "1");

        long inA = product("IN-A", 300, 200, 100, "6", "2.5", groupA);
        long inB = product("IN-B", 300, 200, 100, "6", "2.5", groupB);
        jdbc.update("update products set outbound_flow = 'shipping' where id = ?", inB);
        long run = jdbc.queryForObject("""
                insert into classification_runs (warehouse_id, window_start, window_end)
                values (?, DATE '2026-11-01', DATE '2026-11-30') returning id
                """, Long.class, warehouse);
        jdbc.update("""
                insert into product_classes (classification_run_id, warehouse_id, product_id,
                    abc_class, xyz_class, movement_count)
                values (?, ?, ?, 'A', 'X', 100), (?, ?, ?, 'C', 'Z', 2)
                """, run, warehouse, inA, run, warehouse, inB);
        batchA = incoming("BATCH-A", inA, 2, "12", "5");
        batchB = incoming("BATCH-B", inB, 2, "12", "5");
        batchWithoutGroup = incoming("BATCH-NONE",
                product("IN-NONE", 300, 200, 100, "6", "2.5", null), 2, "12", "5");
        oversizedBatch = incoming("BATCH-HUGE",
                product("IN-HUGE", 1000, 1000, 1000, "1000", "1", null), 1, "1000", "1");
    }

    private long zone(long wh, String code, String tier) {
        return jdbc.queryForObject("""
                insert into zones (warehouse_id, code, name, zone_type, tier_to_picking, tier_to_shipping)
                values (?, ?, ?, 'storage', cast(? as access_tier), 'middle') returning id
                """, Long.class, wh, code, code, tier);
    }

    private long group(String code) {
        return jdbc.queryForObject("""
                insert into compat_groups (warehouse_id, code, name) values (?, ?, ?) returning id
                """, Long.class, warehouse, code, code);
    }

    private long location(long wh, long zoneId, String code, String capacity, String maxWeight,
                          int length, int width, int height, String occupiedVolume,
                          String occupiedWeight, boolean active, int distance) {
        return jdbc.queryForObject("""
                insert into locations (warehouse_id, zone_id, code, volume_capacity_dm3, max_weight_kg,
                    max_length_mm, max_width_mm, max_height_mm, distance_to_receiving_m,
                    distance_to_picking_m, distance_to_shipping_m, is_active, occupied_volume_dm3, occupied_weight_kg)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id
                """, Long.class, wh, zoneId, code, new BigDecimal(capacity), new BigDecimal(maxWeight),
                length, width, height, distance, distance + 2, distance + 5, active,
                new BigDecimal(occupiedVolume), new BigDecimal(occupiedWeight));
    }

    private long product(String sku, int length, int width, int height, String volume, String weight, Long group) {
        return jdbc.queryForObject("""
                insert into products (warehouse_id, sku, name, length_mm, width_mm, height_mm,
                    unit_volume_dm3, unit_weight_kg, compat_group_id, outbound_flow)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, 'picking') returning id
                """, Long.class, warehouse, sku, sku, length, width, height,
                new BigDecimal(volume), new BigDecimal(weight), group);
    }

    private long incoming(String code, long product, int quantity, String volume, String weight) {
        return jdbc.queryForObject("""
                insert into batches (warehouse_id, product_id, batch_code, quantity, volume_dm3, weight_kg,
                    receiving_date, expiry_date)
                values (?, ?, ?, ?, ?, ?, DATE '2026-12-01', DATE '2026-12-20') returning id
                """, Long.class, warehouse, product, code, quantity,
                new BigDecimal(volume), new BigDecimal(weight));
    }

    private long placed(String code, long product, long location, String volume, String weight) {
        return jdbc.queryForObject("""
                insert into batches (warehouse_id, product_id, batch_code, quantity, volume_dm3, weight_kg,
                    receiving_date, status, current_location_id, placed_at)
                values (?, ?, ?, 1, ?, ?, DATE '2026-12-01', 'placed', ?, CURRENT_TIMESTAMP) returning id
                """, Long.class, warehouse, product, code, new BigDecimal(volume), new BigDecimal(weight), location);
    }
}
