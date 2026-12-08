package com.warehouse.slotting.service;

import com.warehouse.slotting.entity.Batch;
import com.warehouse.slotting.entity.Location;
import com.warehouse.slotting.exception.UseCaseException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
public class ConstraintViolationService {
    public enum Category { CAPACITY, DIMENSIONS, COMPATIBILITY, LOCATION, SHELF_LIFE, OTHER }

    public record Entry(long id, long batchId, String batchCode, long locationId, String locationCode,
                        Category category, String reason, OffsetDateTime occurredAt) {}
    public record Report(List<Entry> content, boolean hasNext) {}

    private static final int PAGE_SIZE = 25;
    private final JdbcTemplate db;

    public ConstraintViolationService(JdbcTemplate db) {
        this.db = db;
    }

    public void record(long warehouseId, Batch batch, Location location, OffsetDateTime at, List<String> reasons) {
        db.batchUpdate("""
                INSERT INTO constraint_violations
                    (warehouse_id, batch_id, batch_code, location_id, location_code, category, reason, occurred_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, reasons.stream().distinct().map(reason -> new Object[]{
                warehouseId, batch.getId(), batch.getBatchCode(), location.getId(), location.getCode(),
                category(reason).name(), reason, at
        }).toList());
    }

    public Report report(long warehouseId, OffsetDateTime from, OffsetDateTime until, Category category, int page) {
        if (warehouseId <= 0 || page < 0 || (from != null && until != null && !until.isAfter(from))) {
            throw new UseCaseException(UseCaseException.Kind.INVALID_INPUT, "Invalid violation report filters");
        }

        var sql = new StringBuilder("""
                SELECT id, batch_id, batch_code, location_id, location_code, category, reason, occurred_at
                FROM constraint_violations WHERE warehouse_id = ?
                """);
        var parameters = new ArrayList<Object>();
        parameters.add(warehouseId);
        if (from != null) {
            sql.append(" AND occurred_at >= ?");
            parameters.add(from);
        }
        if (until != null) {
            sql.append(" AND occurred_at < ?");
            parameters.add(until);
        }
        if (category != null) {
            sql.append(" AND category = ?");
            parameters.add(category.name());
        }
        sql.append(" ORDER BY occurred_at DESC, id DESC LIMIT ? OFFSET ?");
        parameters.add(PAGE_SIZE + 1);
        parameters.add((long) page * PAGE_SIZE);
        var entries = db.query(sql.toString(), (rs, row) -> new Entry(
                rs.getLong("id"), rs.getLong("batch_id"), rs.getString("batch_code"),
                rs.getLong("location_id"), rs.getString("location_code"),
                Category.valueOf(rs.getString("category")), rs.getString("reason"),
                rs.getObject("occurred_at", OffsetDateTime.class)
        ), parameters.toArray());
        boolean hasNext = entries.size() > PAGE_SIZE;
        return new Report(List.copyOf(entries.subList(0, Math.min(entries.size(), PAGE_SIZE))), hasNext);
    }

    private static Category category(String reason) {
        return switch (reason) {
            case "INSUFFICIENT_VOLUME", "INSUFFICIENT_WEIGHT_CAPACITY" -> Category.CAPACITY;
            case "DIMENSIONS_EXCEEDED" -> Category.DIMENSIONS;
            case "INCOMPATIBLE_PRODUCTS" -> Category.COMPATIBILITY;
            case "LOCATION_INACTIVE", "NOT_STORAGE_LOCATION", "WAREHOUSE_MISMATCH" -> Category.LOCATION;
            case "BATCH_EXPIRED" -> Category.SHELF_LIFE;
            default -> Category.OTHER;
        };
    }
}
