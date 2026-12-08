package com.warehouse.slotting.warehouse;

import com.warehouse.slotting.entity.AccessTier;
import com.warehouse.slotting.exception.UseCaseException;
import com.warehouse.slotting.exception.UseCaseException.Kind;
import com.warehouse.slotting.warehouse.WarehouseStructureController.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class WarehouseStructureService {
    private static final String ZONE_FIELDS = "id, code, name, tier_to_picking::text, tier_to_shipping::text";
    private static final String LOCATION_FIELDS = """
            id, version, code, zone_id, volume_capacity_dm3, max_weight_kg, max_length_mm,
            max_width_mm, max_height_mm, distance_to_receiving_m, distance_to_picking_m,
            distance_to_shipping_m, is_active
            """;

    private final JdbcTemplate db;

    WarehouseStructureService(JdbcTemplate db) {
        this.db = db;
    }

    @Transactional(readOnly = true)
    public Structure list(long warehouse) {
        requireLiveWarehouse(warehouse);
        return new Structure(
                db.query("select " + ZONE_FIELDS
                        + " from zones where warehouse_id=? and zone_type='storage' order by code",
                        (rs, i) -> zone(rs), warehouse),
                db.query("select " + LOCATION_FIELDS + " from locations where warehouse_id=? order by code",
                        (rs, i) -> location(rs), warehouse));
    }

    @Transactional
    public ZoneView saveZone(long warehouse, Long id, ZoneInput input) {
        requireLiveWarehouse(warehouse);
        String picking = input.tierToPicking().name().toLowerCase(Locale.ROOT);
        String shipping = input.tierToShipping().name().toLowerCase(Locale.ROOT);
        try {
            if (id == null) {
                return db.queryForObject("""
                        insert into zones (warehouse_id, code, name, zone_type, tier_to_picking, tier_to_shipping)
                        values (?, ?, ?, 'storage', cast(? as access_tier), cast(? as access_tier))
                        returning
                        """ + ZONE_FIELDS, (rs, i) -> zone(rs), warehouse, input.code().strip(),
                        input.name().strip(), picking, shipping);
            }
            return db.query("""
                    update zones set code=?, name=?, tier_to_picking=cast(? as access_tier),
                                     tier_to_shipping=cast(? as access_tier)
                    where warehouse_id=? and id=? and zone_type='storage' returning
                    """ + ZONE_FIELDS, (rs, i) -> zone(rs), input.code().strip(), input.name().strip(),
                    picking, shipping, warehouse, id).stream().findFirst()
                    .orElseThrow(() -> new UseCaseException(Kind.NOT_FOUND, "Storage zone not found"));
        } catch (DuplicateKeyException ex) {
            throw new UseCaseException(Kind.CONFLICT, "Zone code already exists in this warehouse");
        }
    }

    @Transactional
    public LocationView saveLocation(long warehouse, Long id, LocationInput input) {
        requireLiveWarehouse(warehouse);
        if (db.queryForList("""
                select id from zones where warehouse_id=? and id=? and zone_type='storage' for key share
                """, Long.class, warehouse, input.zoneId()).isEmpty()) {
            throw new UseCaseException(Kind.INVALID_INPUT, "Select a storage zone in this warehouse");
        }

        var fields = new ArrayList<Object>(Arrays.asList(input.code().strip(), input.zoneId(), input.capacityDm3(),
                input.maxWeightKg(), input.maxLengthMm(), input.maxWidthMm(), input.maxHeightMm(),
                input.distanceToReceivingM(), input.distanceToPickingM(), input.distanceToShippingM(), input.active()));
        fields.add(warehouse);
        try {
            if (id == null) {
                return db.queryForObject("""
                        insert into locations (code, zone_id, volume_capacity_dm3, max_weight_kg, max_length_mm,
                            max_width_mm, max_height_mm, distance_to_receiving_m, distance_to_picking_m,
                            distance_to_shipping_m, is_active, warehouse_id)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning
                        """ + LOCATION_FIELDS, (rs, i) -> location(rs), fields.toArray());
            }
            if (input.version() == null) {
                throw new UseCaseException(Kind.INVALID_INPUT, "Location version is required for editing");
            }
            var current = db.query("""
                    select version, occupied_volume_dm3, occupied_weight_kg from locations
                    where warehouse_id=? and id=? for update
                    """, (rs, i) -> new Occupancy(rs.getLong(1), rs.getBigDecimal(2), rs.getBigDecimal(3)),
                    warehouse, id).stream().findFirst()
                    .orElseThrow(() -> new UseCaseException(Kind.NOT_FOUND, "Location not found"));
            if (current.version() != input.version()) {
                throw new UseCaseException(Kind.CONFLICT, "Location changed. Refresh its details and try again");
            }
            if (input.capacityDm3().compareTo(current.volume()) < 0 || input.maxWeightKg().compareTo(current.weight()) < 0) {
                throw new UseCaseException(Kind.CONFLICT, "Capacity and weight limit cannot be below current occupancy");
            }
            fields.add(id);
            return db.queryForObject("""
                    update locations set code=?, zone_id=?, volume_capacity_dm3=?, max_weight_kg=?, max_length_mm=?,
                        max_width_mm=?, max_height_mm=?, distance_to_receiving_m=?, distance_to_picking_m=?,
                        distance_to_shipping_m=?, is_active=?, version=version+1
                    where warehouse_id=? and id=? returning
                    """ + LOCATION_FIELDS, (rs, i) -> location(rs), fields.toArray());
        } catch (DuplicateKeyException ex) {
            throw new UseCaseException(Kind.CONFLICT, "Location code already exists in this warehouse");
        }
    }

    private record Occupancy(long version, java.math.BigDecimal volume, java.math.BigDecimal weight) {}

    private void requireLiveWarehouse(long warehouse) {
        if (!Boolean.TRUE.equals(db.queryForObject(
                "select exists(select 1 from warehouses where id=? and kind='live')", Boolean.class, warehouse))) {
            throw new UseCaseException(Kind.NOT_FOUND, "Live warehouse not found");
        }
    }

    private static ZoneView zone(ResultSet rs) throws SQLException {
        return new ZoneView(rs.getLong(1), rs.getString(2), rs.getString(3),
                AccessTier.valueOf(rs.getString(4).toUpperCase(Locale.ROOT)),
                AccessTier.valueOf(rs.getString(5).toUpperCase(Locale.ROOT)));
    }

    private static LocationView location(ResultSet rs) throws SQLException {
        return new LocationView(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getLong(4),
                rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getInt(7), rs.getInt(8), rs.getInt(9),
                rs.getBigDecimal(10), rs.getBigDecimal(11), rs.getBigDecimal(12), rs.getBoolean(13));
    }
}
