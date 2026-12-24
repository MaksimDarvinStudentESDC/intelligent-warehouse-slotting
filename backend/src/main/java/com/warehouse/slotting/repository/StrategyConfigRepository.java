package com.warehouse.slotting.repository;

import com.warehouse.slotting.tracing.WarehouseSpan;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.Optional;

@Repository
public class StrategyConfigRepository {

    private final JdbcTemplate jdbc;

    public StrategyConfigRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @WarehouseSpan("warehouse.db.strategy_top_n")
    public Optional<Integer> findDefaultTopN() {
        return jdbc.query("""
                SELECT top_n FROM strategy_configs WHERE is_default = TRUE
                """, (rs, rowNum) -> rs.getInt("top_n")).stream().findFirst();
    }

    @WarehouseSpan("warehouse.db.strategy_config")
    public Optional<StrategyConfigRow> findDefaultWeightedScore() {
        return jdbc.query("""
                SELECT id,
                       name,
                       version,
                       w_distance,
                       w_class,
                       w_shelf_life,
                       w_density,
                       low_shelf_life_days
                FROM strategy_configs
                WHERE strategy_code = 'weighted_score'
                  AND is_default = TRUE
                """,
                (rs, rowNum) -> new StrategyConfigRow(
                        rs.getLong("id"),
                        rs.getString("name"),
                        rs.getInt("version"),
                        rs.getBigDecimal("w_distance"),
                        rs.getBigDecimal("w_class"),
                        rs.getBigDecimal("w_shelf_life"),
                        rs.getBigDecimal("w_density"),
                        rs.getInt("low_shelf_life_days")
                )
        ).stream().findFirst();
    }

    public record StrategyConfigRow(
            Long id,
            String name,
            int version,
            BigDecimal distanceWeight,
            BigDecimal classWeight,
            BigDecimal expiryWeight,
            BigDecimal utilizationWeight,
            int expiryHorizonDays
    ) {
    }
}