package com.warehouse.slotting.service;

import com.warehouse.slotting.WarehouseSlottingApplication;
import com.warehouse.slotting.dto.CreateBatchRequest;
import com.warehouse.slotting.exception.UseCaseException;
import com.warehouse.slotting.support.WarehouseTestDatabase;
import java.time.LocalDate;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.*;

class BatchCodeConcurrencyPostgresTest {
    @Test
    void duplicateCommittedAfterPrecheckReturnsConflict() throws Exception {
        try (var db = WarehouseTestDatabase.start();
             var app = new SpringApplicationBuilder(WarehouseSlottingApplication.class)
                     .initializers(context -> context.getBeanFactory()
                             .registerSingleton("dataSource", db.jdbc().getDataSource()))
                     .run("--server.port=0", "--spring.flyway.enabled=false",
                             "--app.jwt.secret=MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA=")) {
            var jdbc = db.jdbc();
            long warehouse = db.warehouse("Batch code race");
            long first = product(jdbc, warehouse, "FIRST");
            long second = product(jdbc, warehouse, "SECOND");
            var service = app.getBean(CatalogService.class);
            var request = new CreateBatchRequest(second, "SAME", 1, LocalDate.now(), null);

            // Separate products avoid serialization on the product row lock.
            try (var worker = Executors.newSingleThreadExecutor();
                 var writer = jdbc.getDataSource().getConnection()) {
                writer.setAutoCommit(false);
                try (var statement = writer.prepareStatement("""
                        insert into batches (warehouse_id, product_id, batch_code, quantity,
                            volume_dm3, weight_kg, receiving_date)
                        values (?, ?, 'SAME', 1, 1, 1, current_date) returning pg_backend_pid()
                        """)) {
                    statement.setLong(1, warehouse);
                    statement.setLong(2, first);
                    int pid;
                    try (var rs = statement.executeQuery()) {
                        assertTrue(rs.next());
                        pid = rs.getInt(1);
                    }
                    var result = worker.submit(() -> service.createBatch(request));
                    // Hold the first insert uncommitted until the second reaches the unique index.
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                    boolean blocked = false;
                    while (!result.isDone() && System.nanoTime() < deadline) {
                        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                                select exists(select 1 from pg_stat_activity
                                  where datname = current_database() and ? = any(pg_blocking_pids(pid)))
                                """, Boolean.class, pid))) {
                            blocked = true;
                            break;
                        }
                        Thread.sleep(25);
                    }
                    writer.commit();
                    assertTrue(blocked, "Second transaction did not reach the contested insert");
                    var failure = assertThrows(ExecutionException.class, () -> result.get(10, TimeUnit.SECONDS));
                    var conflict = assertInstanceOf(UseCaseException.class, failure.getCause());
                    assertEquals(UseCaseException.Kind.CONFLICT, conflict.kind());
                    assertEquals("Batch code already exists in warehouse", conflict.getMessage());
                }
            }
            assertEquals(1L, jdbc.queryForObject(
                    "select count(*) from batches where warehouse_id=? and batch_code='SAME'", Long.class, warehouse));
            assertEquals("NEXT", service.createBatch(
                    new CreateBatchRequest(second, "NEXT", 1, LocalDate.now(), null)).batchCode());
        }
    }

    private long product(JdbcTemplate jdbc, long warehouse, String sku) {
        return jdbc.queryForObject("""
                insert into products (warehouse_id, sku, name, length_mm, width_mm, height_mm,
                    unit_volume_dm3, unit_weight_kg, outbound_flow)
                values (?, ?, 'Test product', 100, 100, 100, 1, 1, 'picking') returning id
                """, Long.class, warehouse, sku);
    }
}
