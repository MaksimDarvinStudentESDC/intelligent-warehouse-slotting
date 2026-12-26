package com.warehouse.slotting.service;

import com.warehouse.slotting.WarehouseSlottingApplication;
import com.warehouse.slotting.dto.PlacementRequest;
import com.warehouse.slotting.support.WarehouseTestDatabase;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

/** Verifies atomic putaway against PostgreSQL, not mocked repositories. */
class PlacementRollbackPostgresTest {
    @Test
    void failureAfterFlushedPlacementAndMovementInsertRollsBackEverything() {
        try (var db = WarehouseTestDatabase.start();
             var app = new SpringApplicationBuilder(WarehouseSlottingApplication.class)
                     .initializers(context -> context.getBeanFactory()
                             .registerSingleton("dataSource", db.jdbc().getDataSource()))
                     .run("--server.port=0", "--spring.flyway.enabled=false",
                             "--app.jwt.secret=MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA=")) {
            JdbcTemplate jdbc = db.jdbc();
            long warehouse = db.warehouse("Rollback putaway");
            long operator = jdbc.queryForObject("""
                    insert into users (login, full_name, password_hash, role)
                    values ('rollback-test', 'Test operator', 'unused-test-hash', 'planner') returning id
                    """, Long.class);
            long zone = jdbc.queryForObject("""
                    insert into zones (warehouse_id, code, name, zone_type, tier_to_picking, tier_to_shipping)
                    values (?, 'FAST', 'Fast storage', 'storage', 'fast', 'fast') returning id
                    """, Long.class, warehouse);
            long location = jdbc.queryForObject("""
                    insert into locations (warehouse_id, zone_id, code, volume_capacity_dm3, max_weight_kg,
                        max_length_mm, max_width_mm, max_height_mm, distance_to_receiving_m,
                        distance_to_picking_m, distance_to_shipping_m)
                    values (?, ?, 'ROLLBACK', 10, 10, 100, 100, 100, 10, 10, 10) returning id
                    """, Long.class, warehouse, zone);
            long product = jdbc.queryForObject("""
                    insert into products (warehouse_id, sku, name, length_mm, width_mm, height_mm,
                        unit_volume_dm3, unit_weight_kg, outbound_flow)
                    values (?, 'ROLLBACK', 'Fixture', 100, 100, 100, 1, 1, 'picking') returning id
                    """, Long.class, warehouse);
            long batch = jdbc.queryForObject("""
                    insert into batches (warehouse_id, product_id, batch_code, quantity, volume_dm3, weight_kg,
                        receiving_date)
                    values (?, ?, 'ROLLBACK-A', 6, 6, 6, current_date) returning id
                    """, Long.class, warehouse, product);
            long version = jdbc.queryForObject("select version from locations where id=?", Long.class, location);
            assertUnplaced(jdbc, batch, location, version);

            // A test-only AFTER INSERT trigger verifies the failure is reached after the
            // batch and location writes were flushed, then rejects the movement insert.
            // WarehouseTestDatabase isolates and disposes the schema/container.
            jdbc.execute("""
                    create function test_force_placement_rollback() returns trigger
                    language plpgsql as $$
                    begin
                        if not exists (
                            select 1 from batches b join locations l on l.id = b.current_location_id
                            where b.id = new.batch_id and l.id = new.to_location_id
                              and b.status = 'placed' and b.placed_at is not null
                              and l.occupied_volume_dm3 = 6 and l.occupied_weight_kg = 6
                        ) then
                            raise exception 'ROLLBACK_TEST_PRECONDITION_FAILED';
                        end if;
                        raise exception 'ROLLBACK_TEST_FORCED_FAILURE' using errcode = '23514';
                    end;
                    $$
                    """);
            jdbc.execute("""
                    create trigger test_force_placement_rollback
                    after insert on stock_movements for each row
                    execute function test_force_placement_rollback()
                    """);

            var service = app.getBean(PlacementService.class);
            var request = new PlacementRequest(batch, location, version);
            var failure = assertThrows(RuntimeException.class, () -> service.confirm(request, operator));
            assertTrue(hasCauseMessage(failure, "ROLLBACK_TEST_FORCED_FAILURE"),
                    () -> "Expected deliberate post-flush database failure, got: " + failure);
            // Independent JDBC reads outside the failed service transaction.
            assertUnplaced(jdbc, batch, location, version);

            // Remove the test trigger and prove the same request is still valid.
            jdbc.execute("drop trigger test_force_placement_rollback on stock_movements");
            jdbc.execute("drop function test_force_placement_rollback()");
            var receipt = service.confirm(request, operator);
            assertNotNull(receipt);
            assertEquals("placed", jdbc.queryForObject("select status::text from batches where id=?", String.class, batch));
            assertEquals(location, jdbc.queryForObject("select current_location_id from batches where id=?", Long.class, batch));
            assertNotNull(jdbc.queryForObject("select placed_at from batches where id=?", java.sql.Timestamp.class, batch));
            assertAmount(jdbc, location, "occupied_volume_dm3", 6);
            assertAmount(jdbc, location, "occupied_weight_kg", 6);
            assertEquals(1L, movements(jdbc, batch));
        }
    }

    private static void assertUnplaced(JdbcTemplate jdbc, long batch, long location, long version) {
        assertEquals("awaiting_putaway", jdbc.queryForObject(
                "select status::text from batches where id=?", String.class, batch));
        assertNull(jdbc.queryForObject("select current_location_id from batches where id=?", Long.class, batch));
        assertNull(jdbc.queryForObject("select placed_at from batches where id=?", java.sql.Timestamp.class, batch));
        assertAmount(jdbc, location, "occupied_volume_dm3", 0);
        assertAmount(jdbc, location, "occupied_weight_kg", 0);
        assertEquals(version, jdbc.queryForObject("select version from locations where id=?", Long.class, location));
        assertEquals(0L, movements(jdbc, batch));
    }

    private static void assertAmount(JdbcTemplate jdbc, long location, String column, int expected) {
        BigDecimal value = jdbc.queryForObject(
                "select " + column + " from locations where id=?", BigDecimal.class, location);
        assertNotNull(value);
        assertEquals(0, BigDecimal.valueOf(expected).compareTo(value));
    }

    private static long movements(JdbcTemplate jdbc, long batch) {
        return jdbc.queryForObject("select count(*) from stock_movements where batch_id=?", Long.class, batch);
    }

    private static boolean hasCauseMessage(Throwable error, String marker) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause.getMessage() != null && cause.getMessage().contains(marker)) return true;
        }
        return false;
    }
}
