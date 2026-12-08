package com.warehouse.slotting.dataimport;

import static com.warehouse.slotting.dataimport.ProductImportService.Type.*;
import static com.warehouse.slotting.exception.UseCaseException.Kind.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.warehouse.slotting.dataimport.ProductImportService.Job;
import com.warehouse.slotting.dataimport.ProductImportService.RowError;
import com.warehouse.slotting.dataimport.ProductImportService.Type;
import com.warehouse.slotting.exception.UseCaseException;
import com.warehouse.slotting.support.WarehouseTestDatabase;
import java.time.Duration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class ProductImportPostgresTest {
    private static WarehouseTestDatabase database;
    private static ProductImportService importer;
    private static long author;

    private static final String PRODUCT_HEADER =
            "sku,name,length_mm,width_mm,height_mm,unit_weight_kg,outbound_flow,compat_group_code,shelf_life_days\n";
    private static final String PRODUCT_ROW = "SKU,Test product,100,100,100,0.250,picking,,\n";

    @BeforeAll
    static void startDatabase() {
        database = WarehouseTestDatabase.start();
        importer = new ProductImportService(database.jdbc(), new ObjectMapper(),
                new TransactionTemplate(new DataSourceTransactionManager(database.jdbc().getDataSource())));
    }

    @BeforeEach
    void resetFixtures() {
        database.jdbc().execute("truncate warehouses, users cascade");
        author = database.jdbc().queryForObject("""
                insert into users (login, full_name, password_hash, role)
                values ('planner', 'Import tester', 'unused', 'planner') returning id
                """, Long.class);
    }

    @AfterAll
    static void closeDatabase() {
        if (importer != null) importer.stop();
        if (database != null) database.close();
    }

    @Test
    void importsValidProductsAndReportsConflictingAndInvalidRowsWithoutChangingExistingData() {
        long warehouse = database.warehouse("Product import");
        var job = completed(products, warehouse, PRODUCT_HEADER + PRODUCT_ROW + PRODUCT_ROW + """
                SKU,Changed name,100,100,100,0.250,picking,,
                BAD,Bad dimensions,0,100,100,1,picking,,
                GROUP,Unknown group,100,100,100,1,picking,UNKNOWN,
                GOOD,Last valid row,100,100,100,1,shipping,,
                """, 2, 1, 3);

        assertThat(job.errors()).extracting(RowError::line).containsExactly(4L, 5L, 6L);
        assertThat(job.errors()).extracting(RowError::reason).first().asString().contains("SKU already");
        assertThat(job.errors().get(1).reason()).contains("length_mm");
        assertThat(job.errors().get(2).reason()).contains("Compatibility group not found");
        assertThat(database.jdbc().queryForList("""
                select name from products where warehouse_id=? order by sku
                """, String.class, warehouse)).containsExactly("Last valid row", "Test product");

        assertThatExceptionOfType(UseCaseException.class).isThrownBy(() -> importer.status(products, job.id(), -1))
                .satisfies(ex -> assertThat(ex.kind()).isEqualTo(NOT_FOUND));
        assertThatExceptionOfType(UseCaseException.class).isThrownBy(() -> importer.status(zones, job.id(), author))
                .satisfies(ex -> assertThat(ex.kind()).isEqualTo(NOT_FOUND));
    }

    @Test
    void importsZonesAndLocationsAndReportsMissingStorageZonesAndChangedDuplicates() {
        long warehouse = database.warehouse("Structure import");
        var zoneJob = completed(zones, warehouse, """
                code,name,zone_type,tier_to_picking,tier_to_shipping
                Z,Storage,storage,fast,middle
                Z,Storage,storage,fast,middle
                Z,Changed,storage,fast,middle
                REC,Receiving,receiving,,
                REC2,Other receiving,receiving,,
                """, 2, 1, 2);
        assertThat(zoneJob.errors()).extracting(RowError::reason)
                .containsExactly("Zone code already has different data: Z", "Warehouse already has a zone of type receiving");

        var locationJob = completed(locations, warehouse, """
                code,zone_code,volume_capacity_dm3,max_weight_kg,max_length_mm,max_width_mm,max_height_mm,distance_to_receiving_m,distance_to_picking_m,distance_to_shipping_m
                L,Z,100,250,1000,1000,1000,0,5,8
                L,Z,100,250,1000,1000,1000,0,5,8
                L,Z,120,250,1000,1000,1000,0,5,8
                BAD,REC,100,250,1000,1000,1000,0,5,8
                """, 1, 1, 2);
        assertThat(locationJob.errors()).extracting(RowError::reason)
                .containsExactly("Location code already has different data: L", "Storage zone not found: REC");
        assertThat(database.jdbc().queryForObject("""
                select volume_capacity_dm3 from locations where warehouse_id=? and code='L'
                """, java.math.BigDecimal.class, warehouse)).isEqualByComparingTo("100");
    }

    @Test
    void importsCompatibilityGroupsAndTreatsReversedConflictPairsAsDuplicates() {
        long warehouse = database.warehouse("Compatibility import");
        var groups = completed(compat_groups, warehouse, """
                code,name
                FOOD,Food
                CLEAN,Cleaning
                FOOD,Food
                FOOD,Changed food
                """, 2, 1, 1);
        assertThat(groups.errors()).extracting(RowError::line).containsExactly(5L);

        var conflicts = completed(compat_conflicts, warehouse, """
                group_a_code,group_b_code
                CLEAN,FOOD
                FOOD,CLEAN
                UNKNOWN,CLEAN
                FOOD,UNKNOWN
                """, 1, 1, 2);
        assertThat(conflicts.errors()).containsExactly(new RowError(4, "Compatibility group not found: UNKNOWN"),
                new RowError(5, "Compatibility group not found: UNKNOWN"));
        assertThat(database.jdbc().queryForObject(
                "select count(*) from compat_conflicts where warehouse_id=? and group_a_id < group_b_id",
                Long.class, warehouse)).isEqualTo(1L);
    }

    @Test
    void importsBatchesAndOutboundHistoryAndKeepsOriginalDataOnRetry() {
        long warehouse = database.warehouse("Batch and history import");
        completed(products, warehouse, PRODUCT_HEADER + PRODUCT_ROW, 1, 0, 0);
        database.jdbc().update("""
                insert into products (warehouse_id, sku, name, length_mm, width_mm, height_mm, unit_volume_dm3,
                    unit_weight_kg, outbound_flow, is_archived)
                values (?, 'OLD', 'Archived product', 100, 100, 100, 1, 1, 'picking', true)
                """, warehouse);

        var batchJob = completed(batches, warehouse, """
                batch_code,sku,quantity,receiving_date,expiry_date
                B1,SKU,2,2026-12-01,
                B1,SKU,2,2026-12-01,
                B1,SKU,3,2026-12-01,
                B2,MISSING,1,2026-12-01,
                B3,OLD,1,2026-12-01,
                """, 1, 1, 3);
        assertThat(batchJob.errors()).extracting(RowError::reason).containsExactly(
                "Batch code already has different data: B1", "Product SKU not found: MISSING",
                "Product is archived: OLD");
        assertThat(database.jdbc().queryForObject(
                "select weight_kg from batches where warehouse_id=? and batch_code='B1'",
                java.math.BigDecimal.class, warehouse)).isEqualByComparingTo("0.5");

        var history = completed(outbound_history, warehouse, """
                sku,event_date,quantity,picks_count
                SKU,2026-12-02,12,3
                SKU,2026-12-02,12,3
                SKU,2026-12-02,14,4
                MISSING,2026-12-02,10,2
                """, 1, 1, 2);
        assertThat(history.errors()).extracting(RowError::reason).containsExactly(
                "Outbound history already has different data: SKU on 2026-12-02", "Product SKU not found: MISSING");
        assertThat(database.jdbc().queryForObject("""
                select h.quantity from outbound_history h join products p on p.id=h.product_id
                where p.warehouse_id=? and p.sku='SKU'
                """, Integer.class, warehouse)).isEqualTo(12);
    }

    @Test
    void rejectsMalformedUploadsBeforeCreatingAJob() {
        long warehouse = database.warehouse("Invalid uploads");
        byte[] validCsv = (PRODUCT_HEADER + PRODUCT_ROW).getBytes(UTF_8);
        assertThatExceptionOfType(UseCaseException.class)
                .isThrownBy(() -> importer.submit(products, -1, author, "data.csv", validCsv))
                .satisfies(ex -> assertThat(ex.kind()).isEqualTo(NOT_FOUND));
        assertInvalidUpload(warehouse, " ", validCsv);
        assertInvalidUpload(warehouse, "a".repeat(256), validCsv);
        assertInvalidUpload(warehouse, "data.csv", new byte[]{(byte) 0xC3, 0x28});
        assertInvalidUpload(warehouse, "data.csv", "wrong,header\na,b\n".getBytes(UTF_8));
        assertThat(database.jdbc().queryForObject(
                "select count(*) from import_jobs where warehouse_id=?", Long.class, warehouse)).isZero();
    }

    private static void assertInvalidUpload(long warehouse, String file, byte[] bytes) {
        assertThatExceptionOfType(UseCaseException.class)
                .isThrownBy(() -> importer.submit(products, warehouse, author, file, bytes))
                .satisfies(ex -> assertThat(ex.kind()).isEqualTo(INVALID_INPUT));
    }

    private static Job completed(Type type, long warehouse, String csv, int imported, int skipped, int failed) {
        long id = importer.submit(type, warehouse, author, "data.csv", csv.getBytes(UTF_8));
        Job job = await().atMost(Duration.ofSeconds(15)).until(() -> importer.status(type, id, author),
                state -> "completed".equals(state.status()) || "failed".equals(state.status()));
        assertThat(job.status()).as("Import job %s, error: %s", id, job.failureReason()).isEqualTo("completed");
        assertThat(job.fileName()).isEqualTo("data.csv");
        assertThat(job.total()).isEqualTo(imported + skipped + failed);
        assertThat(job.imported()).isEqualTo(imported);
        assertThat(job.skipped()).isEqualTo(skipped);
        assertThat(job.failed()).isEqualTo(failed);
        assertThat(job.errors()).hasSize(failed);
        return job;
    }
}
