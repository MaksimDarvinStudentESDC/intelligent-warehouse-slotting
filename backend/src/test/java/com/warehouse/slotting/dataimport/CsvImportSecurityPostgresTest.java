package com.warehouse.slotting.dataimport;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.warehouse.slotting.WarehouseSlottingApplication;
import com.warehouse.slotting.repository.UserRepository;
import com.warehouse.slotting.security.JwtService;
import com.warehouse.slotting.support.WarehouseTestDatabase;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.springframework.boot.autoconfigure.web.servlet.MultipartProperties;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

/**
 * HTTP regressions for CSV import security. Use only a local random-port Spring Boot
 * instance and an isolated WarehouseTestDatabase. All marker values are benign.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Execution(ExecutionMode.SAME_THREAD)
class CsvImportSecurityPostgresTest {
    private static final String PRODUCT_HEADER = "sku,name,length_mm,width_mm,height_mm,unit_weight_kg,outbound_flow,compat_group_code,shelf_life_days\n";
    private static final String ZONE_HEADER = "code,name,zone_type,tier_to_picking,tier_to_shipping\n";
    private static final String LOCATION_HEADER = "code,zone_code,volume_capacity_dm3,max_weight_kg,max_length_mm,max_width_mm,max_height_mm,distance_to_receiving_m,distance_to_picking_m,distance_to_shipping_m\n";
    private static final String GROUP_HEADER = "code,name\n";
    private static final String CONFLICT_HEADER = "group_a_code,group_b_code\n";
    private static final String BATCH_HEADER = "batch_code,sku,quantity,receiving_date,expiry_date\n";
    private static final String HISTORY_HEADER = "sku,event_date,quantity,picks_count\n";
    private static final List<String> IMPORT_TYPES = List.of("products", "zones", "locations", "compat_groups",
            "compat_conflicts", "batches", "outbound_history");
    private static final String HTML = "<b data-nfr3>literal</b>";
    private static final String MISSING = "M' OR '1'='1 --";

    private WarehouseTestDatabase db;
    private JdbcTemplate jdbc;
    private ConfigurableApplicationContext app;
    private HttpClient client;
    private ObjectMapper mapper;
    private String base;
    private long warehouse;
    private String planner, secondPlanner;
    private List<String> deniedRoles;

    @BeforeAll
    void start() {
        db = WarehouseTestDatabase.start();
        jdbc = db.jdbc();
        // The schema permits a single LIVE warehouse. Use unique fixture keys and
        // relative counts rather than creating a separate warehouse per test case.
        warehouse = db.warehouse("CSV security regression");
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        app = new SpringApplicationBuilder(WarehouseSlottingApplication.class)
                .initializers(context -> context.getBeanFactory().registerSingleton("dataSource", jdbc.getDataSource()))
                .run("--server.port=0", "--spring.flyway.enabled=false",
                        "--app.jwt.secret=" + Base64.getEncoder().encodeToString(key));
        mapper = app.getBean(ObjectMapper.class);
        client = HttpClient.newHttpClient();
        int port = ((ServletWebServerApplicationContext) app).getWebServer().getPort();
        base = "http://127.0.0.1:" + port + "/api/imports/";
        planner = createAccount("csv-planner", "planner");
        secondPlanner = createAccount("csv-planner-other", "planner");
        deniedRoles = List.of(createAccount("csv-operator", "operator"), createAccount("csv-manager", "manager"),
                createAccount("csv-business", "business_manager"), createAccount("csv-admin", "admin"));
    }

    @AfterAll
    void close() {
        try {
            if (client != null) client.close();
        } finally {
            try {
                if (app != null) app.close();
            } finally {
                if (db != null) db.close();
            }
        }
    }

    @Test
    void productAndFilenameMarkersRemainLiteralAndConflictsDoNotOverwrite() throws Exception {
        long before = productCount();
        String sku = "CSV-P' OR '1'='1 --";
        String name = "Supplier's, \"quoted\" product — " + HTML;
        String fileName = "nfr3-' OR '1'='1 -- <b>.csv";
        String keepSku = "CSV-P-KEEP";
        String keepName = "Unrelated product";
        long jobsBefore = jobCount();
        JsonNode result = completed("products", fileName, PRODUCT_HEADER
                + productRow(keepSku, keepName)
                + productRow(sku, name)
                + productRow(sku, name)
                + productRow(sku, "Unexpected replacement"), 2, 1, 1);
        long id = result.path("id").asLong();
        assertEquals(jobsBefore + 1, jobCount());
        assertEquals(fileName, jdbc.queryForObject("select file_name from import_jobs where id=?", String.class, id));
        assertEquals(name, productName(sku));
        assertEquals(keepName, productName(keepSku));
        assertEquals(before + 2, productCount());
        assertEquals("SKU already has different data: " + sku, result.path("errors").get(0).path("reason").asText());
        assertEquals(5L, result.path("errors").get(0).path("line").asLong());
    }

    @Test
    void structureCodesAndReferencesAreLiteral() throws Exception {
        long zonesBefore = count("select count(*) from zones where warehouse_id=?", warehouse);
        long cellsBefore = count("select count(*) from locations where warehouse_id=?", warehouse);
        String zone = "Z' OR '1'='1 --";
        String cell = "L' OR '1'='1 --";
        String keepZone = "CSV-Z-KEEP";
        completed("zones", "zones.csv", ZONE_HEADER
                + row(keepZone, "Sentinel storage", "storage", "fast", "middle")
                + row(zone, HTML, "storage", "middle", "remaining"), 2, 0, 0);
        long zoneId = jdbc.queryForObject("select id from zones where warehouse_id=? and code=?", Long.class, warehouse, zone);
        assertEquals(HTML, jdbc.queryForObject("select name from zones where id=?", String.class, zoneId));
        JsonNode locations = completed("locations", "locations.csv", LOCATION_HEADER
                + locationRow("CSV-L-KEEP", keepZone)
                + locationRow(cell, zone)
                + locationRow("CSV-L-MISSING", MISSING), 2, 0, 1);
        assertEquals(zoneId, jdbc.queryForObject("select zone_id from locations where warehouse_id=? and code=?", Long.class, warehouse, cell));
        assertEquals(0L, count("select count(*) from locations where warehouse_id=? and code=?", warehouse, "CSV-L-MISSING"));
        assertEquals("Storage zone not found: " + MISSING, locations.path("errors").get(0).path("reason").asText());
        assertEquals(zonesBefore + 2, count("select count(*) from zones where warehouse_id=?", warehouse));
        assertEquals(cellsBefore + 2, count("select count(*) from locations where warehouse_id=?", warehouse));
        assertEquals("Sentinel storage", jdbc.queryForObject("select name from zones where warehouse_id=? and code=?", String.class, warehouse, keepZone));
    }

    @Test
    void compatibilityGroupsAndConflictLookupsDoNotSelectUnrelatedGroups() throws Exception {
        long groupsBefore = count("select count(*) from compat_groups where warehouse_id=?", warehouse);
        long conflictsBefore = count("select count(*) from compat_conflicts where warehouse_id=?", warehouse);
        String first = "G' OR '1'='1 --";
        String second = "CSV-G2";
        String third = "CSV-G-KEEP";
        completed("compat_groups", "groups.csv", GROUP_HEADER + row(first, HTML) + row(second, "=1+1")
                + row(third, "Unrelated group"), 3, 0, 0);
        assertEquals(HTML, jdbc.queryForObject("select name from compat_groups where warehouse_id=? and code=?", String.class, warehouse, first));
        // Formula-like data is stored as text. This is not a spreadsheet-export test.
        assertEquals("=1+1", jdbc.queryForObject("select name from compat_groups where warehouse_id=? and code=?", String.class, warehouse, second));
        long a = groupId(first);
        long b = groupId(second);
        long sentinel = groupId(third);
        long productsBefore = productCount();
        JsonNode groupedProducts = completed("products", "group-products.csv", PRODUCT_HEADER
                + row("CSV-G-PRODUCT", "Grouped product", "100", "100", "100", "1", "picking", first, "")
                + row("CSV-G-BAD", "Missing group", "100", "100", "100", "1", "picking", MISSING, ""), 1, 0, 1);
        assertEquals(a, jdbc.queryForObject("select compat_group_id from products where warehouse_id=? and sku=?",
                Long.class, warehouse, "CSV-G-PRODUCT"));
        assertEquals("Compatibility group not found: " + MISSING, groupedProducts.path("errors").get(0).path("reason").asText());
        assertEquals(productsBefore + 1, productCount());
        JsonNode conflicts = completed("compat_conflicts", "conflicts.csv", CONFLICT_HEADER
                + row(first, second) + row(second, first) + row(MISSING, second), 1, 1, 1);
        assertEquals("Compatibility group not found: " + MISSING, conflicts.path("errors").get(0).path("reason").asText());
        assertEquals(1L, count("select count(*) from compat_conflicts where warehouse_id=? and group_a_id=? and group_b_id=?",
                warehouse, Math.min(a, b), Math.max(a, b)));
        assertEquals(0L, count("select count(*) from compat_conflicts where warehouse_id=? and (group_a_id=? or group_b_id=?)", warehouse, sentinel, sentinel));
        assertEquals(groupsBefore + 3, count("select count(*) from compat_groups where warehouse_id=?", warehouse));
        assertEquals(conflictsBefore + 1, count("select count(*) from compat_conflicts where warehouse_id=?", warehouse));
    }

    @Test
    void batchAndHistoryLookupsUseExactSkuAndKeepUnrelatedDataUnchanged() throws Exception {
        String sku = "CSV-B' OR '1'='1 --";
        String keep = "CSV-B-KEEP";
        String batchCode = "B' OR '1'='1 --";
        completed("products", "batch-products.csv", PRODUCT_HEADER + productRow(sku, "Batch product")
                + productRow(keep, "Sentinel batch product"), 2, 0, 0);
        long product = productId(sku);
        long keepProduct = productId(keep);
        long batchesBefore = count("select count(*) from batches where warehouse_id=?", warehouse);
        long historyBefore = historyCount();
        JsonNode batches = completed("batches", "batches.csv", BATCH_HEADER
                + row("CSV-BATCH-KEEP", keep, "3", "2026-12-01", "")
                + row(batchCode, sku, "2", "2026-12-01", "")
                + row("CSV-BATCH-BAD", MISSING, "1", "2026-12-01", "")
                + row(batchCode, sku, "9", "2026-12-01", ""), 2, 0, 2);
        assertEquals("Product SKU not found: " + MISSING, batches.path("errors").get(0).path("reason").asText());
        assertEquals("Batch code already has different data: " + batchCode, batches.path("errors").get(1).path("reason").asText());
        assertEquals(product, jdbc.queryForObject("select product_id from batches where warehouse_id=? and batch_code=?", Long.class, warehouse, batchCode));
        assertEquals(2, jdbc.queryForObject("select quantity from batches where warehouse_id=? and batch_code=?", Integer.class, warehouse, batchCode));
        assertEquals(3, jdbc.queryForObject("select quantity from batches where warehouse_id=? and batch_code=?", Integer.class, warehouse, "CSV-BATCH-KEEP"));
        assertEquals(batchesBefore + 2, count("select count(*) from batches where warehouse_id=?", warehouse));
        JsonNode history = completed("outbound_history", "history.csv", HISTORY_HEADER
                + row(keep, "2026-12-02", "7", "2")
                + row(sku, "2026-12-02", "12", "3")
                + row(MISSING, "2026-12-02", "99", "9")
                + row(sku, "2026-12-02", "99", "9"), 2, 0, 2);
        assertEquals("Product SKU not found: " + MISSING, history.path("errors").get(0).path("reason").asText());
        assertEquals("Outbound history already has different data: " + sku + " on 2026-12-02", history.path("errors").get(1).path("reason").asText());
        assertEquals(12, jdbc.queryForObject("select quantity from outbound_history where product_id=?", Integer.class, product));
        assertEquals(7, jdbc.queryForObject("select quantity from outbound_history where product_id=?", Integer.class, keepProduct));
        assertEquals(historyBefore + 2, historyCount());
    }

    @Test
    void allSevenImportTypesRequireAnAuthenticatedPlanner() throws Exception {
        long jobs = jobCount();
        long products = productCount();
        byte[] csv = (PRODUCT_HEADER + productRow("CSV-AUTH", "Control")).getBytes(UTF_8);
        for (String type : IMPORT_TYPES) {
            upload(type, Long.toString(warehouse), "auth.csv", csv, null, 401);
            for (String token : deniedRoles) {
                upload(type, Long.toString(warehouse), "auth.csv", csv, token, 403);
            }
        }
        assertEquals(jobs, jobCount());
        assertEquals(products, productCount());
    }

    @Test
    void importJobProgressCannotBeReadByAnotherPlannerOrWrongType() throws Exception {
        JsonNode own = completed("products", "owner.csv", PRODUCT_HEADER + productRow("CSV-OWNER", "Owner control"), 1, 0, 0);
        long id = own.path("id").asLong();
        assertEquals(id, status("products", id, planner, 200).path("id").asLong());
        status("products", id, secondPlanner, 404);
        status("zones", id, planner, 404);
        status("products", id, null, 401);
        for (String token : deniedRoles) status("products", id, token, 403);
        assertEquals("Owner control", productName("CSV-OWNER"));
    }

    @Test
    void malformedCsvAndInvalidUtf8DoNotCreateJobsOrProducts() throws Exception {
        long jobs = jobCount();
        long products = productCount();
        String id = Long.toString(warehouse);
        for (String invalid : List.of("", PRODUCT_HEADER, "wrong,header\na,b\n",
                PRODUCT_HEADER + "\"unterminated,product,100,100,100,1,picking,,\n")) {
            upload("products", id, "invalid.csv", invalid.getBytes(UTF_8), planner, 400);
        }
        upload("products", id, "invalid-utf8.csv", new byte[]{(byte) 0xC3, 0x28}, planner, 400);
        assertEquals(jobs, jobCount());
        assertEquals(products, productCount());
    }

    @Test
    void invalidFileMetadataAndWarehouseParameterDoNotCreateJobs() throws Exception {
        long jobs = jobCount();
        long products = productCount();
        byte[] csv = (PRODUCT_HEADER + productRow("CSV-META", "Control")).getBytes(UTF_8);
        String id = Long.toString(warehouse);
        upload("products", id, " ", csv, planner, 400);
        upload("products", id, "x".repeat(256), csv, planner, 400);
        upload("products", id, null, csv, planner, 400); // No file part.
        upload("products", null, "valid.csv", csv, planner, 400); // No warehouseId.
        upload("products", id + "%20OR%201%3D1", "valid.csv", csv, planner, 400);
        upload("products", "-1", "valid.csv", csv, planner, 404);
        assertEquals(jobs, jobCount());
        assertEquals(products, productCount());
    }

    @Test
    void invalidRowsAreIsolatedAndValidRowsStillImport() throws Exception {
        long before = productCount();
        String csv = PRODUCT_HEADER + productRow("CSV-ROW-FIRST", "First valid row")
                + productRow("CSV-ROW-NUL", "Nul" + (char) 0 + "character")
                + productRow("x".repeat(65), "Too long")
                + row("CSV-ROW-NUMERIC", "Invalid length", "1 OR 1=1", "100", "100", "1", "picking", "", "")
                + row("CSV-ROW-FLOW", "Invalid flow", "100", "100", "100", "1", "picking' OR '1'='1", "", "")
                + row("CSV-ROW-COLUMNS", "Too few columns")
                + productRow("CSV-ROW-LAST", "Last valid row");
        JsonNode job = completed("products", "mixed.csv", csv, 2, 0, 5);
        assertEquals(before + 2, productCount());
        assertEquals("First valid row", productName("CSV-ROW-FIRST"));
        assertEquals("Last valid row", productName("CSV-ROW-LAST"));
        for (String sku : List.of("CSV-ROW-NUL", "x".repeat(65), "CSV-ROW-NUMERIC", "CSV-ROW-FLOW", "CSV-ROW-COLUMNS")) {
            assertEquals(0L, count("select count(*) from products where warehouse_id=? and sku=?", warehouse, sku));
        }
        for (int i = 0; i < 5; i++) assertEquals(i + 3L, job.path("errors").get(i).path("line").asLong());
        assertEquals("Row contains a null character", job.path("errors").get(0).path("reason").asText());
    }

    @Test
    void uploadAboveEffectiveMultipartFileLimitIsRejectedBeforeJobCreation() throws Exception {
        long limit = app.getBean(MultipartProperties.class).getMaxFileSize().toBytes();
        // Keep this a bounded local test. Larger configured limits need a separately
        // sized test environment; do not allocate arbitrary amounts of memory.
        assertTrue(limit > 0 && limit <= 16L * 1024 * 1024,
                "Expected a finite effective file limit at most 16 MiB for this regression; actual bytes: " + limit);
        byte[] oversized = new byte[Math.toIntExact(limit + 1)];
        Arrays.fill(oversized, (byte) 'a');
        long jobs = jobCount();
        long products = productCount();
        upload("products", Long.toString(warehouse), "oversized.csv", oversized, planner, 413);
        assertEquals(jobs, jobCount());
        assertEquals(products, productCount());
    }

    private String createAccount(String login, String role) {
        String hash = app.getBean(PasswordEncoder.class).encode(UUID.randomUUID().toString());
        long id = jdbc.queryForObject("""
                insert into users (login, full_name, password_hash, role)
                values (?, ?, ?, ?::user_role) returning id
                """, Long.class, login, "CSV regression fixture", hash, role);
        return app.getBean(JwtService.class).generateToken(app.getBean(UserRepository.class).findById(id).orElseThrow());
    }

    private JsonNode completed(String type, String file, String csv, int imported, int skipped, int failed) throws Exception {
        JsonNode accepted = upload(type, Long.toString(warehouse), file, csv.getBytes(UTF_8), planner, 202);
        long id = accepted.path("id").asLong();
        assertTrue(id > 0, "Accepted import must return a job ID");
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        JsonNode result;
        do {
            result = status(type, id, planner, 200);
            String state = result.path("status").asText();
            if ("completed".equals(state) || "failed".equals(state)) break;
            Thread.sleep(50);
        } while (System.nanoTime() < deadline);
        assertEquals("completed", result.path("status").asText(), "Job " + id + " failed or timed out: " + result.path("failureReason"));
        assertEquals(id, result.path("id").asLong());
        assertEquals(file, result.path("fileName").asText());
        assertEquals(imported + skipped + failed, result.path("total").asInt(-1));
        assertEquals(imported, result.path("imported").asInt(-1));
        assertEquals(skipped, result.path("skipped").asInt(-1));
        assertEquals(failed, result.path("failed").asInt(-1));
        assertTrue(result.path("errors").isArray());
        assertEquals(failed, result.path("errors").size());
        return result;
    }

    private JsonNode upload(String type, String warehouseParam, String fileName, byte[] csv, String token, int expected) throws Exception {
        String boundary = "nfr3-" + UUID.randomUUID();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.writeBytes(("--" + boundary + "\r\n").getBytes(UTF_8));
        if (fileName == null) {
            body.writeBytes("Content-Disposition: form-data; name=\"note\"\r\n\r\nno file\r\n".getBytes(UTF_8));
        } else {
            body.writeBytes(("Content-Disposition: form-data; name=\"file\"; filename=\"" + fileName
                    + "\"\r\nContent-Type: text/csv\r\n\r\n").getBytes(UTF_8));
            body.writeBytes(csv);
            body.writeBytes("\r\n".getBytes(UTF_8));
        }
        body.writeBytes(("--" + boundary + "--\r\n").getBytes(UTF_8));
        String path = type + (warehouseParam == null ? "" : "?warehouseId=" + warehouseParam);
        var request = request(path, token).header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build();
        return send(request, expected);
    }

    private JsonNode status(String type, long id, String token, int expected) throws Exception {
        return send(request(type + "/" + id, token).GET().build(), expected);
    }

    private HttpRequest.Builder request(String path, String token) {
        var builder = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json");
        if (token != null) builder.header("Authorization", "Bearer " + token);
        return builder;
    }

    private JsonNode send(HttpRequest request, int expected) throws Exception {
        var response = client.send(request, HttpResponse.BodyHandlers.ofString(UTF_8));
        assertEquals(expected, response.statusCode(), () -> request.method() + " " + request.uri().getPath()
                + "; response: " + response.body().substring(0, Math.min(600, response.body().length())));
        return expected < 400 ? mapper.readTree(response.body()) : null;
    }

    private static String row(String... values) {
        return String.join(",", Arrays.stream(values).map(v -> "\"" + v.replace("\"", "\"\"") + "\"").toList()) + "\n";
    }

    private static String productRow(String sku, String name) {
        return row(sku, name, "100", "100", "100", "1", "picking", "", "");
    }

    private static String locationRow(String code, String zoneCode) {
        return row(code, zoneCode, "100", "250", "1000", "1000", "1000", "0", "5", "8");
    }

    private long count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private long productCount() { return count("select count(*) from products where warehouse_id=?", warehouse); }
    private long jobCount() { return count("select count(*) from import_jobs where warehouse_id=?", warehouse); }
    private long historyCount() { return count("select count(*) from outbound_history h join products p on p.id=h.product_id where p.warehouse_id=?", warehouse); }
    private String productName(String sku) { return jdbc.queryForObject("select name from products where warehouse_id=? and sku=?", String.class, warehouse, sku); }
    private long productId(String sku) { return jdbc.queryForObject("select id from products where warehouse_id=? and sku=?", Long.class, warehouse, sku); }
    private long groupId(String code) { return jdbc.queryForObject("select id from compat_groups where warehouse_id=? and code=?", Long.class, warehouse, code); }
}
