package com.warehouse.slotting.experiment.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import com.warehouse.slotting.experiment.model.*;

import java.util.*;

@Repository
public class ScenarioRepository {
    final JdbcTemplate db;

    public ScenarioRepository(JdbcTemplate db) {
        this.db = db;
    }

    public record Stored(long id, long warehouse, Map<Long, Long> batches, Map<Long, Long> locations) {
    }

    private long id(String sql, Object... args) {
        return db.queryForObject(sql, Long.class, args);
    }

    private String lower(Enum<?> e) {
        return e.name().toLowerCase(Locale.ROOT);
    }

    public Stored save(long experiment, WarehouseSnapshot s, String params, String version) {
        var d = s.definition();
        long wh = id("insert into warehouses(name,kind) values (?,'simulation') returning id", "experiment-" + experiment + "-" + d.code());
        String kind = switch (d.type()) {
            case S1 -> "ordinary";
            case S2 -> "high_utilization";
            case S3 -> "short_shelf_life";
        };
        long sid = id("insert into scenarios(experiment_id,warehouse_id,name,kind,purpose,seed,generator_version,generator_params) values (?,?,?,?::scenario_kind,?::scenario_purpose,?,?,?::jsonb) returning id", experiment, wh, d.code(), kind, lower(d.purpose()), d.seed(), version, params);
        Map<Long, Long> locations = new HashMap<>(), products = new HashMap<>(), batches = new HashMap<>();
        Map<String, Long> zones = new HashMap<>(), groups = new HashMap<>();
        for (var l : s.locations().values()) {
            String key = lower(l.tierToPicking()) + "-" + lower(l.tierToShipping());
            long z = zones.computeIfAbsent(key, k -> id("insert into zones(warehouse_id,code,name,zone_type,tier_to_picking,tier_to_shipping) values (?,?,?,'storage',?::access_tier,?::access_tier) returning id", wh, k, k, lower(l.tierToPicking()), lower(l.tierToShipping())));
            locations.put(l.id(), id("insert into locations(warehouse_id,zone_id,code,volume_capacity_dm3,max_weight_kg,max_length_mm,max_width_mm,max_height_mm,distance_to_receiving_m,distance_to_picking_m,distance_to_shipping_m,is_active) values (?,?,?,?,?,?,?,?,?,?,?,?) returning id", wh, z, l.code(), l.volumeCapacityDm3(), l.maxWeightKg(), l.maxLengthMm(), l.maxWidthMm(), l.maxHeightMm(), l.distanceToReceivingM(), l.distanceToPickingM(), l.distanceToShippingM(), l.active()));
        }
        for (var x : s.products().values()) {
            Long g = x.compatibilityGroup() == null ? null : groups.computeIfAbsent(x.compatibilityGroup(), k -> id("insert into compat_groups(warehouse_id,code,name) values (?,?,?) returning id", wh, k, k));
            products.put(x.id(), id("insert into products(warehouse_id,sku,name,length_mm,width_mm,height_mm,unit_volume_dm3,unit_weight_kg,compat_group_id,shelf_life_days,outbound_flow) values (?,?,?,?,?,?,?,?,?,?,?::outbound_flow) returning id", wh, x.sku(), x.name(), x.lengthMm(), x.widthMm(), x.heightMm(), x.unitVolumeDm3(), x.unitWeightKg(), g, x.shelfLifeDays(), lower(x.outboundFlow())));
        }
        for (var x : s.conflicts()) {
            Long a = groups.get(x.firstGroup()), b = groups.get(x.secondGroup());
            if (a != null && b != null)
                db.update("insert into compat_conflicts(warehouse_id,group_a_id,group_b_id) values (?,?,?)", wh, Math.min(a, b), Math.max(a, b));
        }
        for (var b : java.util.stream.Stream.concat(s.initialStock().stream(), s.arrivals().stream()).toList())
            batches.put(b.id(), id("insert into batches(warehouse_id,product_id,batch_code,quantity,volume_dm3,weight_kg,receiving_date,expiry_date,arrival_seq) values (?,?,?,?,?,?,?,?,?) returning id", wh, products.get(b.productId()), b.code(), b.quantity(), b.volumeDm3(), b.weightKg(), b.receivingDate(), b.expiryDate(), b.arrivalSeq() > 0 ? b.arrivalSeq() : null));
        return new Stored(sid, wh, batches, locations);
    }
}