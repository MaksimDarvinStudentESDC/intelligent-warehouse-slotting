package com.warehouse.slotting.dataimport;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.warehouse.slotting.exception.UseCaseException;
import com.warehouse.slotting.tracing.WarehouseTracing;
import jakarta.annotation.PreDestroy;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ProductImportService {
    private static final Logger LOG = LoggerFactory.getLogger(ProductImportService.class);
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final TransactionTemplate transaction;
    private final WarehouseTracing tracing;
    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(
            1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(8));

    enum Type {
        products, zones, locations, compat_groups, compat_conflicts, batches, outbound_history;

        List<? extends ProductCsv.Row<?>> parse(String text) {
            return switch (this) {
                case products -> ProductCsv.parse(text);
                case zones -> WarehouseStructureCsv.zones(text);
                case locations -> WarehouseStructureCsv.locations(text);
                case compat_groups -> CompatibilityCsv.groups(text);
                case compat_conflicts -> CompatibilityCsv.conflicts(text);
                case batches -> BatchCsv.parse(text);
                case outbound_history -> OutboundHistoryCsv.parse(text);
            };
        }
    }

    public record RowError(long line, String reason) {}
    public record Job(long id, String fileName, String status, int total, int imported,
                      int skipped, int failed, List<RowError> errors, String failureReason) {}
    private record RowResult(String counter, RowError error) {}

    public ProductImportService(JdbcTemplate db, ObjectMapper json, TransactionTemplate transaction) {
        this(db, json, transaction, WarehouseTracing.disabled());
    }

    @Autowired
    public ProductImportService(JdbcTemplate db, ObjectMapper json, TransactionTemplate transaction,
                                WarehouseTracing tracing) {
        this.db = db;
        this.json = json;
        this.transaction = transaction;
        this.tracing = tracing;
    }

    @PreDestroy
    void stop() {
        executor.shutdown();
    }

    long submit(Type type, long warehouse, long user, String fileName, byte[] bytes) {
        long started = System.nanoTime();
        try {
            return submitJob(type, warehouse, user, fileName, bytes);
        } catch (RuntimeException ex) {
            var log = ex instanceof UseCaseException ? LOG.atWarn() : LOG.atError();
            log.addKeyValue("event", "csv_import.submission")
                    .addKeyValue("outcome", ex instanceof UseCaseException ? "rejected" : "failed")
                    .addKeyValue("entity_type", type.name())
                    .addKeyValue("warehouse_id", warehouse)
                    .addKeyValue("duration_ms", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started))
                    .addKeyValue("error_type", ex instanceof UseCaseException error
                            ? error.kind().name() : ex.getClass().getSimpleName())
                    .log("CSV import submission unsuccessful");
            throw ex;
        }
    }

    private long submitJob(Type type, long warehouse, long user, String fileName, byte[] bytes) {
        if (!Boolean.TRUE.equals(db.queryForObject(
                "select exists(select 1 from warehouses where id=? and kind='live')",
                Boolean.class, warehouse))) {
            throw new UseCaseException(UseCaseException.Kind.NOT_FOUND, "Live warehouse not found");
        }
        if (fileName == null || fileName.isBlank() || fileName.length() > 255) {
            throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT, "Invalid file name");
        }
        List<? extends ProductCsv.Row<?>> rows;
        try {
            rows = type.parse(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString());
        } catch (CharacterCodingException ex) {
            throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT, "The file must use UTF-8");
        } catch (IllegalArgumentException ex) {
            throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT, ex.getMessage());
        }
        long id = Objects.requireNonNull(db.queryForObject("""
                insert into import_jobs (warehouse_id, entity_type, file_name, total_rows, created_by)
                values (?, cast(? as import_entity), ?, ?, ?) returning id
                """, Long.class, warehouse, type.name(), fileName, rows.size(), user));
        try {
            executor.execute(tracing.background("warehouse.import.process", () -> run(id, type, warehouse, user, rows)));
        } catch (RejectedExecutionException ex) {
            tracing.markFailure(ex);
            LOG.atWarn().addKeyValue("event", "csv_import.job")
                    .addKeyValue("outcome", "rejected")
                    .addKeyValue("job_id", id)
                    .addKeyValue("entity_type", type.name())
                    .addKeyValue("warehouse_id", warehouse)
                    .addKeyValue("error_type", "QUEUE_FULL")
                    .log("CSV import queue is full");
            finish(id, "failed", "The import queue is full. Try again later.");
        }
        return id;
    }

    Job status(Type type, long id, long user) {
        return db.query("""
                select id, file_name, status::text, total_rows, imported_rows, skipped_rows,
                       error_rows, errors::text, failure_reason
                from import_jobs where id=? and created_by=? and entity_type=cast(? as import_entity)
                """, (rs, row) -> new Job(rs.getLong("id"), rs.getString("file_name"), rs.getString("status"),
                rs.getInt("total_rows"), rs.getInt("imported_rows"), rs.getInt("skipped_rows"),
                rs.getInt("error_rows"), decodeErrors(rs.getString("errors")), rs.getString("failure_reason")),
                id, user, type.name()).stream().findFirst().orElseThrow(
                () -> new UseCaseException(UseCaseException.Kind.NOT_FOUND, "Import job not found"));
    }

    private void run(long id, Type type, long warehouse, long user, List<? extends ProductCsv.Row<?>> rows) {
        long started = System.nanoTime();
        int imported = 0;
        int skipped = 0;
        int errors = 0;
        try {
            db.update("update import_jobs set status='running', started_at=now() where id=?", id);
            LOG.atInfo().addKeyValue("event", "csv_import.job")
                    .addKeyValue("outcome", "started")
                    .addKeyValue("job_id", id)
                    .addKeyValue("entity_type", type.name())
                    .addKeyValue("warehouse_id", warehouse)
                    .addKeyValue("total_rows", rows.size())
                    .log("CSV import started");
            for (ProductCsv.Row<?> row : rows) {
                RowResult committed = transaction.execute(status -> {
                    RowResult result = row.error() != null
                            ? error(row, row.error()) : save(warehouse, user, row);
                    if (result.error() != null) {
                        db.update("""
                                update import_jobs set error_rows=error_rows+1,
                                errors=coalesce(errors, '[]'::jsonb) || cast(? as jsonb) where id=?
                                """, encodeErrors(List.of(result.error())), id);
                    } else if (result.counter().equals("imported")) {
                        db.update("update import_jobs set imported_rows=imported_rows+1 where id=?", id);
                    } else {
                        db.update("update import_jobs set skipped_rows=skipped_rows+1 where id=?", id);
                    }
                    return result;
                });
                if (committed.error() != null) {
                    errors++;
                } else if (committed.counter().equals("imported")) {
                    imported++;
                } else {
                    skipped++;
                }
            }
            finish(id, "completed", null);
        } catch (RuntimeException ex) {
            tracing.markFailure(ex);
            LOG.atError().addKeyValue("event", "csv_import.job")
                    .addKeyValue("outcome", "failed")
                    .addKeyValue("job_id", id)
                    .addKeyValue("entity_type", type.name())
                    .addKeyValue("warehouse_id", warehouse)
                    .addKeyValue("processed_rows", imported + skipped + errors)
                    .addKeyValue("duration_ms", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started))
                    .addKeyValue("error_type", ex.getClass().getSimpleName())
                    .log("CSV import failed");
            finish(id, "failed", "Import stopped. Upload the same file to retry.");
            return;
        }
        LOG.atInfo().addKeyValue("event", "csv_import.job")
                .addKeyValue("outcome", errors == 0 ? "completed" : "completed_with_row_errors")
                .addKeyValue("job_id", id)
                .addKeyValue("entity_type", type.name())
                .addKeyValue("warehouse_id", warehouse)
                .addKeyValue("total_rows", rows.size())
                .addKeyValue("imported_rows", imported)
                .addKeyValue("skipped_rows", skipped)
                .addKeyValue("error_rows", errors)
                .addKeyValue("duration_ms", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started))
                .log("CSV import completed");
    }

    private RowResult save(long warehouse, long user, ProductCsv.Row<?> row) {
        return switch (row.product()) {
            case ProductCsv.Product product -> saveProduct(warehouse, row, product);
            case WarehouseStructureCsv.Zone zone -> saveZone(warehouse, row, zone);
            case WarehouseStructureCsv.Location location -> saveLocation(warehouse, row, location);
            case CompatibilityCsv.Group group -> saveGroup(warehouse, row, group);
            case CompatibilityCsv.Conflict conflict -> saveConflict(warehouse, row, conflict);
            case BatchCsv.Batch batch -> saveBatch(warehouse, user, row, batch);
            case OutboundHistoryCsv.Movement movement -> saveMovement(warehouse, row, movement);
            default -> throw new IllegalStateException("Unsupported import row");
        };
    }

    private RowResult saveProduct(long warehouse, ProductCsv.Row<?> row, ProductCsv.Product p) {
        Long groupId = null;
        if (p.group() != null) {
            groupId = findGroup(warehouse, p.group());
            if (groupId == null) return error(row, "Compatibility group not found: " + p.group());
        }
        int inserted = db.update("""
                insert into products (warehouse_id, sku, name, length_mm, width_mm, height_mm,
                unit_volume_dm3, unit_weight_kg, outbound_flow, compat_group_id, shelf_life_days)
                values (?, ?, ?, ?, ?, ?, ?, ?, cast(? as outbound_flow), ?, ?)
                on conflict (warehouse_id, sku) do nothing
                """, warehouse, p.sku(), p.name(), p.length(), p.width(), p.height(),
                p.volume(), p.weight(), p.flow(), groupId, p.shelfLife());
        if (inserted == 1) return new RowResult("imported", null);

        boolean same = Boolean.TRUE.equals(db.queryForObject("""
                select exists(select 1 from products
                where warehouse_id=? and sku=? and name=? and length_mm=? and width_mm=? and height_mm=?
                and unit_weight_kg=? and outbound_flow=cast(? as outbound_flow)
                and compat_group_id is not distinct from cast(? as bigint)
                and shelf_life_days is not distinct from cast(? as integer))
                """, Boolean.class, warehouse, p.sku(), p.name(), p.length(), p.width(), p.height(),
                p.weight(), p.flow(), groupId, p.shelfLife()));
        return same ? new RowResult("skipped", null) : error(row, "SKU already has different data: " + p.sku());
    }

    private RowResult saveZone(long warehouse, ProductCsv.Row<?> row, WarehouseStructureCsv.Zone zone) {
        int inserted = db.update("""
                insert into zones (warehouse_id, code, name, zone_type, tier_to_picking, tier_to_shipping)
                values (?, ?, ?, cast(? as zone_type), cast(? as access_tier), cast(? as access_tier))
                on conflict do nothing
                """, warehouse, zone.code(), zone.name(), zone.type(), zone.pickingTier(), zone.shippingTier());
        if (inserted == 1) return new RowResult("imported", null);

        boolean same = Boolean.TRUE.equals(db.queryForObject("""
                select exists(select 1 from zones where warehouse_id=? and code=? and name=?
                and zone_type=cast(? as zone_type)
                and tier_to_picking is not distinct from cast(? as access_tier)
                and tier_to_shipping is not distinct from cast(? as access_tier))
                """, Boolean.class, warehouse, zone.code(), zone.name(), zone.type(),
                zone.pickingTier(), zone.shippingTier()));
        if (same) return new RowResult("skipped", null);

        boolean codeExists = Boolean.TRUE.equals(db.queryForObject("""
                select exists(select 1 from zones where warehouse_id=? and code=?)
                """, Boolean.class, warehouse, zone.code()));
        return error(row, codeExists ? "Zone code already has different data: " + zone.code()
                : "Warehouse already has a zone of type " + zone.type());
    }

    private RowResult saveLocation(long warehouse, ProductCsv.Row<?> row, WarehouseStructureCsv.Location location) {
        Long zoneId = db.queryForList("""
                select id from zones where warehouse_id=? and code=? and zone_type='storage' for key share
                """, Long.class, warehouse, location.zoneCode()).stream().findFirst().orElse(null);
        if (zoneId == null) return error(row, "Storage zone not found: " + location.zoneCode());

        int inserted = db.update("""
                insert into locations (warehouse_id, code, zone_id, volume_capacity_dm3, max_weight_kg,
                    max_length_mm, max_width_mm, max_height_mm, distance_to_receiving_m,
                    distance_to_picking_m, distance_to_shipping_m)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                on conflict (warehouse_id, code) do nothing
                """, warehouse, location.code(), zoneId, location.volume(), location.weight(),
                location.length(), location.width(), location.height(), location.receiving(),
                location.picking(), location.shipping());
        if (inserted == 1) return new RowResult("imported", null);

        boolean same = Boolean.TRUE.equals(db.queryForObject("""
                select exists(select 1 from locations where warehouse_id=? and code=? and zone_id=?
                and volume_capacity_dm3=? and max_weight_kg=? and max_length_mm=? and max_width_mm=?
                and max_height_mm=? and distance_to_receiving_m=? and distance_to_picking_m=?
                and distance_to_shipping_m=?)
                """, Boolean.class, warehouse, location.code(), zoneId, location.volume(), location.weight(),
                location.length(), location.width(), location.height(), location.receiving(),
                location.picking(), location.shipping()));
        return same ? new RowResult("skipped", null)
                : error(row, "Location code already has different data: " + location.code());
    }

    private RowResult saveGroup(long warehouse, ProductCsv.Row<?> row, CompatibilityCsv.Group group) {
        int inserted = db.update("""
                insert into compat_groups (warehouse_id, code, name) values (?, ?, ?)
                on conflict (warehouse_id, code) do nothing
                """, warehouse, group.code(), group.name());
        if (inserted == 1) return new RowResult("imported", null);

        boolean same = Boolean.TRUE.equals(db.queryForObject("""
                select exists(select 1 from compat_groups where warehouse_id=? and code=? and name=?)
                """, Boolean.class, warehouse, group.code(), group.name()));
        return same ? new RowResult("skipped", null)
                : error(row, "Compatibility group code already has different data: " + group.code());
    }

    private RowResult saveConflict(long warehouse, ProductCsv.Row<?> row, CompatibilityCsv.Conflict conflict) {
        Long groupA = findGroup(warehouse, conflict.groupA());
        if (groupA == null) return error(row, "Compatibility group not found: " + conflict.groupA());
        Long groupB = findGroup(warehouse, conflict.groupB());
        if (groupB == null) return error(row, "Compatibility group not found: " + conflict.groupB());

        int inserted = db.update("""
                insert into compat_conflicts (warehouse_id, group_a_id, group_b_id)
                values (?, ?, ?) on conflict (group_a_id, group_b_id) do nothing
                """, warehouse, Math.min(groupA, groupB), Math.max(groupA, groupB));
        return new RowResult(inserted == 1 ? "imported" : "skipped", null);
    }

    private Long findGroup(long warehouse, String code) {
        return db.queryForList("""
                select id from compat_groups where warehouse_id=? and code=? for key share
                """, Long.class, warehouse, code).stream().findFirst().orElse(null);
    }

    private record BatchProduct(long id, BigDecimal volume, BigDecimal weight, boolean archived) {}

    private RowResult saveBatch(long warehouse, long user, ProductCsv.Row<?> row, BatchCsv.Batch batch) {
        BatchProduct product = db.query("""
                select id, unit_volume_dm3, unit_weight_kg, is_archived
                from products where warehouse_id=? and sku=? for share
                """, (rs, i) -> new BatchProduct(rs.getLong("id"), rs.getBigDecimal("unit_volume_dm3"),
                rs.getBigDecimal("unit_weight_kg"), rs.getBoolean("is_archived")),
                warehouse, batch.sku()).stream().findFirst().orElse(null);
        if (product == null) return error(row, "Product SKU not found: " + batch.sku());

        // Compare CSV fields only. An existing batch may already have been placed.
        Boolean existing = existingBatchMatches(warehouse, product.id(), batch);
        if (existing != null) return batchResult(row, batch, existing);
        if (product.archived()) return error(row, "Product is archived: " + batch.sku());

        BigDecimal quantity = BigDecimal.valueOf(batch.quantity());
        BigDecimal volume = product.volume().multiply(quantity).setScale(3, RoundingMode.HALF_UP);
        BigDecimal weight = product.weight().multiply(quantity).setScale(3, RoundingMode.HALF_UP);
        if (volume.signum() <= 0 || volume.precision() > 12 || weight.signum() <= 0 || weight.precision() > 12) {
            return error(row, "Calculated batch volume or weight is out of range");
        }

        int inserted = db.update("""
                insert into batches (warehouse_id, product_id, batch_code, quantity, volume_dm3, weight_kg,
                    receiving_date, expiry_date, created_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?)
                on conflict (warehouse_id, batch_code) do nothing
                """, warehouse, product.id(), batch.code(), batch.quantity(), volume, weight,
                batch.receivingDate(), batch.expiryDate(), user);
        if (inserted == 1) return new RowResult("imported", null);
        return batchResult(row, batch, Boolean.TRUE.equals(existingBatchMatches(warehouse, product.id(), batch)));
    }

    private Boolean existingBatchMatches(long warehouse, long productId, BatchCsv.Batch batch) {
        return db.queryForList("""
                select product_id=? and quantity=? and receiving_date=?
                    and expiry_date is not distinct from cast(? as date)
                from batches where warehouse_id=? and batch_code=?
                """, Boolean.class, productId, batch.quantity(), batch.receivingDate(), batch.expiryDate(),
                warehouse, batch.code()).stream().findFirst().orElse(null);
    }

    private RowResult batchResult(ProductCsv.Row<?> row, BatchCsv.Batch batch, boolean same) {
        return same ? new RowResult("skipped", null)
                : error(row, "Batch code already has different data: " + batch.code());
    }

    private RowResult saveMovement(long warehouse, ProductCsv.Row<?> row, OutboundHistoryCsv.Movement movement) {
        Long productId = db.queryForList("""
                select id from products where warehouse_id=? and sku=? for key share
                """, Long.class, warehouse, movement.sku()).stream().findFirst().orElse(null);
        if (productId == null) return error(row, "Product SKU not found: " + movement.sku());

        int inserted = db.update("""
                insert into outbound_history (product_id, event_date, quantity, picks_count)
                values (?, ?, ?, ?) on conflict (product_id, event_date) do nothing
                """, productId, movement.date(), movement.quantity(), movement.picksCount());
        if (inserted == 1) return new RowResult("imported", null);

        boolean same = Boolean.TRUE.equals(db.queryForObject("""
                select exists(select 1 from outbound_history
                    where product_id=? and event_date=? and quantity=? and picks_count=?)
                """, Boolean.class, productId, movement.date(), movement.quantity(), movement.picksCount()));
        return same ? new RowResult("skipped", null)
                : error(row, "Outbound history already has different data: " + movement.sku() + " on " + movement.date());
    }

    private RowResult error(ProductCsv.Row<?> row, String message) {
        return new RowResult(null, new RowError(row.line(), message));
    }

    private void finish(long id, String status, String reason) {
        db.update("""
                update import_jobs set status=cast(? as job_status), failure_reason=?, finished_at=now()
                where id=?
                """, status, reason, id);
    }

    private String encodeErrors(List<RowError> errors) {
        try {
            return json.writeValueAsString(errors);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private List<RowError> decodeErrors(String errors) {
        if (errors == null) return List.of();
        try {
            return json.readValue(errors, new TypeReference<List<RowError>>() {});
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
