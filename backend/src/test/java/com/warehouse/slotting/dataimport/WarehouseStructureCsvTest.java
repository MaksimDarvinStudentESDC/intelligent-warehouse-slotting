package com.warehouse.slotting.dataimport;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class WarehouseStructureCsvTest {
    @Test
    void validatesStorageTiersAndRetainsOtherRows() {
        var rows = WarehouseStructureCsv.zones("""
                code,name,zone_type,tier_to_picking,tier_to_shipping
                A,Storage,storage,fast,middle
                B,Receiving,receiving,,
                C,Invalid,storage,,middle
                D,Invalid,shipping,fast,middle
                """);
        assertEquals("fast", rows.get(0).product().pickingTier());
        assertNull(rows.get(1).product().shippingTier());
        assertEquals(4, rows.get(2).line());
        assertNotNull(rows.get(2).error());
        assertNotNull(rows.get(3).error());
    }

    @Test
    void acceptsZeroDistanceButRejectsZeroCapacityAndExcessPrecision() {
        var rows = WarehouseStructureCsv.locations("""
                code,zone_code,volume_capacity_dm3,max_weight_kg,max_length_mm,max_width_mm,max_height_mm,distance_to_receiving_m,distance_to_picking_m,distance_to_shipping_m
                A,Z,100,250,1000,1000,1000,0,5,8
                B,Z,0,250,1000,1000,1000,10,5,8
                C,Z,100,250,1000,1000,1000,10,5.123,8
                """);
        assertEquals("Z", rows.get(0).product().zoneCode());
        assertTrue(rows.get(1).error().contains("volume_capacity_dm3"));
        assertTrue(rows.get(2).error().contains("distance_to_picking_m"));
    }
}
