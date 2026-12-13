package com.warehouse.slotting.service;

import com.warehouse.slotting.WarehouseSlottingApplication;
import com.warehouse.slotting.dto.PlacementRequest;
import com.warehouse.slotting.exception.UseCaseException;
import com.warehouse.slotting.support.WarehouseTestDatabase;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class PlacementConcurrencyPostgresTest {
    @Test
    void concurrentConfirmationsCannotOverfillTheSameLocation() throws Exception {
        try (var db = WarehouseTestDatabase.start();
             var app = new SpringApplicationBuilder(WarehouseSlottingApplication.class)
                     .initializers(context -> context.getBeanFactory()
                             .registerSingleton("dataSource", db.jdbc().getDataSource()))
                     .run("--server.port=0", "--spring.flyway.enabled=false",
                             "--app.jwt.secret=MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA=")) {
            JdbcTemplate jdbc = db.jdbc();
            long warehouse = db.warehouse("Concurrent putaway");
            long operator = jdbc.queryForObject("""
                    insert into users (login, full_name, password_hash, role)
                    values ('concurrent-test', 'Test operator', 'unused-test-hash', 'planner') returning id
                    """, Long.class);
            long zone = jdbc.queryForObject("""
                    insert into zones (warehouse_id, code, name, zone_type, tier_to_picking, tier_to_shipping)
                    values (?, 'FAST', 'Fast storage', 'storage', 'fast', 'fast') returning id
                    """, Long.class, warehouse);
            long location = jdbc.queryForObject("""
                    insert into locations (warehouse_id, zone_id, code, volume_capacity_dm3, max_weight_kg,
                        max_length_mm, max_width_mm, max_height_mm, distance_to_receiving_m,
                        distance_to_picking_m, distance_to_shipping_m)
                    values (?, ?, 'RACE', 10, 10, 100, 100, 100, 10, 10, 10) returning id
                    """, Long.class, warehouse, zone);
            long product = jdbc.queryForObject("""
                    insert into products (warehouse_id, sku, name, length_mm, width_mm, height_mm,
                        unit_volume_dm3, unit_weight_kg, outbound_flow)
                    values (?, 'RACE', 'Fixture', 100, 100, 100, 1, 1, 'picking') returning id
                    """, Long.class, warehouse);
            long first = batch(jdbc, warehouse, product, "RACE-A");
            long second = batch(jdbc, warehouse, product, "RACE-B");
            var service = app.getBean(PlacementService.class);
            var ready = new CountDownLatch(2);
            var start = new CountDownLatch(1);
            try (var workers = Executors.newFixedThreadPool(2)) {
                var a = workers.submit(() -> confirm(service, first, location, operator, ready, start));
                var b = workers.submit(() -> confirm(service, second, location, operator, ready, start));
                assertTrue(ready.await(10, TimeUnit.SECONDS));
                start.countDown();
                var outcomes = List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS));
                assertEquals(1, outcomes.stream().filter("PLACED"::equals).count());
                assertEquals(1, outcomes.stream().filter("STALE_RECOMMENDATION"::equals).count());
            }
            long waiting = jdbc.queryForObject("""
                    select id from batches where warehouse_id=? and status='awaiting_putaway'
                    """, Long.class, warehouse);
            long currentVersion = jdbc.queryForObject(
                    "select version from locations where id=?", Long.class, location);
            var rejected = assertThrows(UseCaseException.class,
                    () -> service.confirm(new PlacementRequest(waiting, location, currentVersion), operator));
            assertEquals(UseCaseException.Kind.CONFLICT, rejected.kind());
            assertTrue(rejected.getMessage().contains("INSUFFICIENT_VOLUME"));
            assertTrue(rejected.getMessage().contains("INSUFFICIENT_WEIGHT_CAPACITY"));
            assertEquals(1L, jdbc.queryForObject(
                    "select count(*) from batches where current_location_id=? and status='placed'", Long.class, location));
            assertEquals(1L, jdbc.queryForObject(
                    "select count(*) from stock_movements where to_location_id=?", Long.class, location));
            var occupancy = jdbc.queryForMap("""
                    select occupied_volume_dm3, occupied_weight_kg, volume_capacity_dm3, max_weight_kg
                    from locations where id=?
                    """, location);
            assertOccupancy(occupancy.get("occupied_volume_dm3"), occupancy.get("volume_capacity_dm3"));
            assertOccupancy(occupancy.get("occupied_weight_kg"), occupancy.get("max_weight_kg"));
        }
    }

    private static long batch(JdbcTemplate jdbc, long warehouse, long product, String code) {
        return jdbc.queryForObject("""
                insert into batches (warehouse_id, product_id, batch_code, quantity, volume_dm3, weight_kg,
                    receiving_date)
                values (?, ?, ?, 6, 6, 6, current_date) returning id
                """, Long.class, warehouse, product, code);
    }

    private static String confirm(PlacementService service, long batch, long location, long operator,
                                  CountDownLatch ready, CountDownLatch start) throws InterruptedException {
        ready.countDown();
        assertTrue(start.await(10, TimeUnit.SECONDS));
        try {
            service.confirm(new PlacementRequest(batch, location, 0L), operator);
            return "PLACED";
        } catch (UseCaseException error) {
            assertEquals(UseCaseException.Kind.CONFLICT, error.kind());
            return error.getMessage();
        }
    }

    private static void assertOccupancy(Object occupied, Object capacity) {
        BigDecimal value = (BigDecimal) occupied;
        assertEquals(0, value.compareTo(BigDecimal.valueOf(6)));
        assertTrue(value.compareTo((BigDecimal) capacity) <= 0);
    }
}
