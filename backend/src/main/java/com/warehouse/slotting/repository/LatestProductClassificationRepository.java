package com.warehouse.slotting.repository;

import com.warehouse.slotting.tracing.WarehouseSpan;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.List;
import java.time.LocalDate;

@Repository
public class LatestProductClassificationRepository {
    private final JdbcTemplate jdbc;

    public LatestProductClassificationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @WarehouseSpan("warehouse.db.classification")
    public Optional<ProductClasses> findLatest(Long warehouseId, Long productId) {
        return jdbc.query("""
                SELECT pc.abc_class::text, pc.xyz_class::text,
                       cr.window_start, cr.window_end
                FROM product_classes pc
                JOIN classification_runs cr ON cr.id = pc.classification_run_id
                WHERE cr.warehouse_id = ? AND pc.product_id = ?
                ORDER BY cr.calculated_at DESC, cr.id DESC
                LIMIT 1
                """, (rs, rowNum) -> new ProductClasses(rs.getString(1), rs.getString(2), rs.getObject(3, LocalDate.class),
                        rs.getObject(4, LocalDate.class)),
                warehouseId, productId).stream().findFirst();
    }

    @WarehouseSpan("warehouse.db.demand_history")
    public List<Integer> dailyQuantities(Long productId, LocalDate start, LocalDate end) {
        return jdbc.query("""
                SELECT COALESCE(h.quantity, 0)
                FROM generate_series(CAST(? AS date), CAST(? AS date), INTERVAL '1 day') AS d(day)
                LEFT JOIN outbound_history h ON h.product_id = ? AND h.event_date = d.day::date
                ORDER BY d.day
                """, (rs, rowNum) -> rs.getInt(1), start, end, productId);
    }

    public record ProductClasses(String abc, String xyz, LocalDate windowStart, LocalDate windowEnd) {
        public ProductClasses(String abc, String xyz) {
            this(abc, xyz, null, null);
        }

        public boolean coversForecastDate(LocalDate date, int days) {
            return windowStart != null && windowEnd != null
                    && date.isAfter(windowEnd) && !date.isAfter(windowEnd.plusDays(days));
        }
    }
}
