package com.warehouse.slotting.warehouse;

import static com.warehouse.slotting.entity.AccessTier.*;
import static com.warehouse.slotting.exception.UseCaseException.Kind.*;
import static org.assertj.core.api.Assertions.*;

import com.warehouse.slotting.exception.UseCaseException;
import com.warehouse.slotting.exception.UseCaseException.Kind;
import com.warehouse.slotting.support.WarehouseTestDatabase;
import com.warehouse.slotting.warehouse.WarehouseStructureController.LocationInput;
import com.warehouse.slotting.warehouse.WarehouseStructureController.LocationView;
import com.warehouse.slotting.warehouse.WarehouseStructureController.ZoneInput;
import com.warehouse.slotting.warehouse.WarehouseStructureController.ZoneView;
import java.math.BigDecimal;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WarehouseStructurePostgresTest {
    private static WarehouseTestDatabase database;
    private static WarehouseStructureService service;

    @BeforeAll
    static void startDatabase() {
        database = WarehouseTestDatabase.start();
        service = new WarehouseStructureService(database.jdbc());
    }

    @AfterAll
    static void closeDatabase() {
        if (database != null) database.close();
    }

    @BeforeEach
    void resetFixtures() {
        database.jdbc().execute("truncate warehouses cascade");
    }

    @Test
    void createsAndUpdatesStorageZonesAndListsOnlyThoseForTheRequestedWarehouse() {
        long warehouse = database.warehouse("Zone management");
        database.jdbc().update("""
                insert into zones (warehouse_id, code, name, zone_type)
                values (?, 'REC', 'Receiving', 'receiving')
                """, warehouse);
        var original = new ZoneInput(" Z-2 ", " Storage ", FAST, MIDDLE);
        var zone = service.saveZone(warehouse, null, original);
        assertThat(zone).isEqualTo(new ZoneView(zone.id(), "Z-2", "Storage", FAST, MIDDLE));
        var first = service.saveZone(warehouse, null, new ZoneInput("Z-1", "First", FAST, FAST));
        long simulation = database.jdbc().queryForObject("""
                insert into warehouses (name, kind) values ('Simulation', 'simulation') returning id
                """, Long.class);
        database.jdbc().update("""
                insert into zones (warehouse_id, code, name, zone_type, tier_to_picking, tier_to_shipping)
                values (?, 'Z-0', 'Foreign storage', 'storage', 'fast', 'fast')
                """, simulation);
        var updated = service.saveZone(warehouse, zone.id(), new ZoneInput("Z-3", "Updated", REMAINING, FAST));
        assertThat(updated).isEqualTo(new ZoneView(zone.id(), "Z-3", "Updated", REMAINING, FAST));
        assertThat(service.list(warehouse).zones()).containsExactly(first, updated);

        assertRejected(CONFLICT, () -> service.saveZone(warehouse, null, new ZoneInput("Z-1", "Duplicate", FAST, FAST)));
        assertRejected(NOT_FOUND, () -> service.saveZone(warehouse, -1L, original));
        assertRejected(NOT_FOUND, () -> service.list(-1));
    }

    @Test
    void preservesLocationOnInvalidEditsAndUpdatesItsVersionAndActiveState() {
        long warehouse = database.warehouse("Location management");
        var zone = service.saveZone(warehouse, null, new ZoneInput("Z", "Storage", FAST, FAST));
        long simulation = database.jdbc().queryForObject("""
                insert into warehouses (name, kind) values ('Simulation', 'simulation') returning id
                """, Long.class);
        long foreignZone = database.jdbc().queryForObject("""
                insert into zones (warehouse_id, code, name, zone_type, tier_to_picking, tier_to_shipping)
                values (?, 'ZF', 'Foreign storage', 'storage', 'fast', 'fast') returning id
                """, Long.class, simulation);
        var created = service.saveLocation(warehouse, null, location(" L-2 ", zone.id(), 100, 50, true, null));
        var first = service.saveLocation(warehouse, null, location("L-1", zone.id(), 100, 50, true, null));
        database.jdbc().update("update locations set occupied_volume_dm3=20, occupied_weight_kg=10 where id=?",
                created.id());

        assertRejected(INVALID_INPUT, () -> service.saveLocation(warehouse, null,
                location("L-3", foreignZone, 100, 50, true, null)));
        assertRejected(CONFLICT, () -> service.saveLocation(warehouse, null,
                location("L-1", zone.id(), 100, 50, true, null)));
        assertRejected(INVALID_INPUT, () -> service.saveLocation(warehouse, created.id(),
                location("L-2", zone.id(), 100, 50, true, null)));
        assertRejected(NOT_FOUND, () -> service.saveLocation(warehouse, -1L,
                location("L-2", zone.id(), 100, 50, true, created.version())));
        assertRejected(CONFLICT, () -> service.saveLocation(warehouse, created.id(),
                location("L-2", zone.id(), 19, 50, true, created.version())));
        assertRejected(CONFLICT, () -> service.saveLocation(warehouse, created.id(),
                location("L-2", zone.id(), 100, 9, true, created.version())));
        assertThat(service.list(warehouse).locations()).containsExactly(first, created);

        var updated = service.saveLocation(warehouse, created.id(),
                location("L-2", zone.id(), 20, 10, true, created.version()));
        assertThat(updated.version()).isEqualTo(created.version() + 1);
        assertThat(updated.capacityDm3()).isEqualByComparingTo("20");
        assertThat(updated.maxWeightKg()).isEqualByComparingTo("10");
        assertRejected(CONFLICT, () -> service.saveLocation(warehouse, created.id(),
                location("L-2", zone.id(), 100, 50, true, created.version())));
        assertThat(service.list(warehouse).locations()).containsExactly(first, updated);

        var inactive = service.saveLocation(warehouse, first.id(),
                location("L-1", zone.id(), 100, 50, false, first.version()));
        assertThat(inactive.active()).isFalse();
        assertThat(service.list(warehouse).locations()).extracting(LocationView::code).containsExactly("L-1", "L-2");
    }

    private static LocationInput location(String code, long zone, int capacity, int weight, boolean active, Long version) {
        return new LocationInput(code, zone, BigDecimal.valueOf(capacity), BigDecimal.valueOf(weight),
                1000, 1000, 1000, BigDecimal.ZERO, BigDecimal.ONE, BigDecimal.TEN, active, version);
    }

    private static void assertRejected(Kind kind, org.assertj.core.api.ThrowableAssert.ThrowingCallable operation) {
        assertThatExceptionOfType(UseCaseException.class).isThrownBy(operation)
                .satisfies(ex -> assertThat(ex.kind()).isEqualTo(kind));
    }
}
