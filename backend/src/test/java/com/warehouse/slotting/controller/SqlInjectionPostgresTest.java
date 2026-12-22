package com.warehouse.slotting.controller;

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
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * NFR3 regression tests. All requests go to a local test server using the
 * isolated WarehouseTestDatabase schema, never to the deployed application.
 * SQL-like samples are non-destructive; valid text must remain literal data.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Execution(ExecutionMode.SAME_THREAD)
class SqlInjectionPostgresTest {
    private WarehouseTestDatabase db;
    private JdbcTemplate jdbc;
    private ConfigurableApplicationContext app;
    private HttpClient client;
    private ObjectMapper mapper;
    private String base;
    private long warehouse;
    private String planner, operator, manager, admin;
    private final String validPassword = UUID.randomUUID().toString();

    @BeforeAll
    void start() {
        db = WarehouseTestDatabase.start();
        jdbc = db.jdbc();
        // The schema deliberately permits only one LIVE warehouse. All test methods
        // use it with distinct fixture codes and before/after counts.
        warehouse = db.warehouse("SQL input regression");
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        app = new SpringApplicationBuilder(WarehouseSlottingApplication.class)
                .initializers(context -> context.getBeanFactory()
                        .registerSingleton("dataSource", jdbc.getDataSource()))
                .run("--server.port=0", "--spring.flyway.enabled=false",
                        "--app.jwt.secret=" + Base64.getEncoder().encodeToString(key));
        client = HttpClient.newHttpClient();
        mapper = app.getBean(ObjectMapper.class);
        int port = ((ServletWebServerApplicationContext) app).getWebServer().getPort();
        base = "http://127.0.0.1:" + port + "/api";
        planner = createTestAccount("sqli-planner", "planner");
        operator = createTestAccount("sqli-operator", "operator");
        manager = createTestAccount("sqli-manager", "manager");
        admin = createTestAccount("sqli-admin", "admin");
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
    void loginDoesNotAcceptSqlSyntaxAsAuthenticationBypass() throws Exception {
        long usersBefore = count("select count(*) from users");
        var control = write("POST", "/auth/login", null,
                Map.of("login", "sqli-planner", "password", validPassword), 200);
        assertEquals("sqli-planner", control.path("user").path("login").asText());
        assertFalse(control.path("accessToken").asText().isBlank());

        // The real password must not grant access using a non-existent SQL-like login.
        write("POST", "/auth/login", null,
                Map.of("login", "sqli-planner' OR '1'='1' --", "password", validPassword), 401);
        write("POST", "/auth/login", null,
                Map.of("login", "sqli-planner", "password", "' OR '1'='1' --"), 401);
        assertEquals(usersBefore, count("select count(*) from users"));
        assertEquals("planner", jdbc.queryForObject(
                "select role::text from users where login=?", String.class, "sqli-planner"));
    }

    @Test
    void adminAccountFieldsStayLiteralAndAuthenticationUsesExactLogin() throws Exception {
        long before = count("select count(*) from users");
        String login = "account' OR '1'='1' --";
        String name = "O'Reilly; SELECT 1; --";
        String password = UUID.randomUUID().toString();
        var result = write("POST", "/admin/users", admin,
                Map.of("login", login, "fullName", name, "password", password, "role", "operator"), 201);
        long id = result.path("id").asLong();
        assertTrue(id > 0);
        assertEquals(login, result.path("login").asText());
        assertEquals(name, result.path("fullName").asText());
        assertFalse(result.has("passwordHash"));
        assertEquals(login, jdbc.queryForObject("select login from users where id=?", String.class, id));
        assertEquals(name, jdbc.queryForObject("select full_name from users where id=?", String.class, id));
        assertEquals(before + 1, count("select count(*) from users"));
        assertEquals("admin", jdbc.queryForObject(
                "select role::text from users where login=?", String.class, "sqli-admin"));

        var signedIn = write("POST", "/auth/login", null, Map.of("login", login, "password", password), 200);
        assertEquals(id, signedIn.path("user").path("id").asLong());
        write("POST", "/auth/login", null, Map.of("login", login, "password", validPassword), 401);
        assertEquals(before + 1, count("select count(*) from users"));
    }

    @Test
    void catalogueAndBatchWritesDoNotModifyUnrelatedRows() throws Exception {
        long productsBefore = count("select count(*) from products where warehouse_id=?", warehouse);
        long batchesBefore = count("select count(*) from batches where warehouse_id=?", warehouse);
        long sentinel = product(warehouse, "KEEP-P", "Original product");
        long sentinelBatch = batch(sentinel, "KEEP-B");
        var savedProduct = write("POST", "/products", planner,
                productInput(warehouse, "SKU' OR '1'='1' --", "Supplier's item; SELECT 1; --"), 201);
        long id = savedProduct.path("id").asLong();
        assertTrue(id > 0 && id != sentinel);
        assertEquals("SKU' OR '1'='1' --", jdbc.queryForObject("select sku from products where id=?", String.class, id));
        assertEquals("SKU' OR '1'='1' --", savedProduct.path("sku").asText());
        assertEquals("Supplier's item; SELECT 1; --", savedProduct.path("name").asText());
        assertEquals("Supplier's item; SELECT 1; --", jdbc.queryForObject("select name from products where id=?", String.class, id));

        Map<String, Object> edit = new HashMap<>(productInput(warehouse, "SKU'; SELECT 1; --", "Edited O'Reilly"));
        edit.remove("warehouseId");
        var updated = write("PUT", "/products/" + id, planner, edit, 200);
        assertEquals(id, updated.path("id").asLong());
        assertEquals(edit.get("sku"), jdbc.queryForObject("select sku from products where id=?", String.class, id));
        assertEquals(edit.get("name"), jdbc.queryForObject("select name from products where id=?", String.class, id));
        assertEquals("Original product", jdbc.queryForObject("select name from products where id=?", String.class, sentinel));
        assertEquals("KEEP-P", jdbc.queryForObject("select sku from products where id=?", String.class, sentinel));

        String code = "BATCH' OR '1'='1' --";
        var created = write("POST", "/batches", operator, batchInput(id, code), 201);
        long batchId = created.path("id").asLong();
        assertTrue(batchId > 0 && batchId != sentinelBatch);
        assertEquals(code, created.path("batchCode").asText());
        assertEquals(code, jdbc.queryForObject("select batch_code from batches where id=?", String.class, batchId));
        String edited = "BATCH'; SELECT 1; --";
        var changed = write("PUT", "/batches/" + batchId, operator, batchInput(id, edited), 200);
        assertEquals(batchId, changed.path("id").asLong());
        assertEquals(edited, changed.path("batchCode").asText());
        assertEquals(edited, jdbc.queryForObject("select batch_code from batches where id=?", String.class, batchId));
        assertEquals("KEEP-B", jdbc.queryForObject("select batch_code from batches where id=?", String.class, sentinelBatch));
        assertEquals(sentinel, jdbc.queryForObject("select product_id from batches where id=?", Long.class, sentinelBatch));

        var invalidId = new HashMap<>(batchInput(id, "REJECTED"));
        invalidId.put("productId", "1 OR 1=1");
        write("POST", "/batches", operator, invalidId, 400);
        assertEquals(productsBefore + 2, count("select count(*) from products where warehouse_id=?", warehouse));
        assertEquals(batchesBefore + 2, count("select count(*) from batches where warehouse_id=?", warehouse));
    }

    @Test
    void warehouseStructureWritesPreserveQuotesWithoutChangingOtherRecords() throws Exception {
        long zonesBefore = count("select count(*) from zones where warehouse_id=? and zone_type='storage'", warehouse);
        long locationsBefore = count("select count(*) from locations where warehouse_id=?", warehouse);
        String path = "/warehouses/" + warehouse + "/structure";
        long keepZone = write("POST", path + "/zones", manager, zoneInput("KEEP-Z", "Original zone"), 201).path("id").asLong();
        long keepLocation = write("POST", path + "/locations", manager, locationInput(keepZone, "KEEP-L", 2), 201)
                .path("id").asLong();

        String code = "Z' OR '1'='1' --";
        String name = "O'Reilly storage; SELECT 1; --";
        var zone = write("POST", path + "/zones", manager, zoneInput(code, name), 201);
        long zoneId = zone.path("id").asLong();
        assertEquals(code, zone.path("code").asText());
        assertEquals(code, jdbc.queryForObject("select code from zones where id=?", String.class, zoneId));
        assertEquals(name, jdbc.queryForObject("select name from zones where id=?", String.class, zoneId));
        String editedZone = "Z'; SELECT 1; --";
        write("PUT", path + "/zones/" + zoneId, manager, zoneInput(editedZone, "Updated O'Reilly"), 200);
        assertEquals(editedZone, jdbc.queryForObject("select code from zones where id=?", String.class, zoneId));
        assertEquals("Updated O'Reilly", jdbc.queryForObject("select name from zones where id=?", String.class, zoneId));

        String locationCode = "L' OR '1'='1' --";
        var location = write("POST", path + "/locations", manager, locationInput(zoneId, locationCode, 4), 201);
        long locationId = location.path("id").asLong();
        assertEquals(locationCode, location.path("code").asText());
        assertEquals(locationCode, jdbc.queryForObject("select code from locations where id=?", String.class, locationId));
        String updatedCode = "L'; SELECT 1; --";
        Map<String, Object> edit = new HashMap<>(locationInput(zoneId, updatedCode, 4));
        edit.put("version", location.path("version").asLong());
        write("PUT", path + "/locations/" + locationId, manager, edit, 200);
        assertEquals(updatedCode, jdbc.queryForObject("select code from locations where id=?", String.class, locationId));

        assertEquals("KEEP-Z", jdbc.queryForObject("select code from zones where id=?", String.class, keepZone));
        assertEquals("Original zone", jdbc.queryForObject("select name from zones where id=?", String.class, keepZone));
        assertEquals("KEEP-L", jdbc.queryForObject("select code from locations where id=?", String.class, keepLocation));
        assertEquals(zonesBefore + 2, count("select count(*) from zones where warehouse_id=? and zone_type='storage'", warehouse));
        assertEquals(locationsBefore + 2, count("select count(*) from locations where warehouse_id=?", warehouse));
    }

    @Test
    void explicitPlacementOverrideReasonIsStoredAsData() throws Exception {
        long movementsBefore = count("select count(*) from stock_movements where warehouse_id=?", warehouse);
        long productId = product(warehouse, "ITEM", "Placement fixture");
        long batchId = batch(productId, "PLACE");
        String path = "/warehouses/" + warehouse + "/structure";
        long zone = write("POST", path + "/zones", manager, zoneInput("PLACE-Z", "Storage"), 201).path("id").asLong();
        // Distances 0 and 1 precede the structure test's locations (2 and 4)
        // regardless of the order in which the test methods run.
        long near = write("POST", path + "/locations", manager, locationInput(zone, "NEAR", 0), 201).path("id").asLong();
        long far = write("POST", path + "/locations", manager, locationInput(zone, "FAR", 1), 201).path("id").asLong();

        var ranked = request("GET", "/recommendations/batches/" + batchId + "?strategy=nearest_feasible&topN=2",
                operator, null, 200).path("recommendations");
        assertEquals(2, ranked.size());
        assertEquals(near, ranked.get(0).path("locationId").asLong());
        assertEquals(far, ranked.get(1).path("locationId").asLong());

        String reason = "Operator's choice; SELECT 1; --";
        long version = jdbc.queryForObject("select version from locations where id=?", Long.class, far);
        var placed = write("POST", "/placements/confirm", operator,
                Map.of("batchId", batchId, "locationId", far, "locationVersion", version,
                        "strategy", "nearest_feasible", "recommendedLocationId", near, "overrideReason", reason), 201);
        long movement = placed.path("movementId").asLong();
        assertTrue(movement > 0);
        assertEquals(reason, jdbc.queryForObject("select override_reason from stock_movements where id=?", String.class, movement));
        assertEquals(Boolean.TRUE, jdbc.queryForObject("select is_override from stock_movements where id=?", Boolean.class, movement));
        assertEquals(far, jdbc.queryForObject("select current_location_id from batches where id=?", Long.class, batchId));
        assertEquals(movementsBefore + 1, count("select count(*) from stock_movements where warehouse_id=?", warehouse));
        assertEquals(0L, count("select count(*) from stock_movements where to_location_id=?", near));
    }

    @Test
    void experimentNameAndVersionAreStoredLiterally() throws Exception {
        long before = count("select count(*) from experiments");
        String name = "Experiment's label; SELECT 1; --";
        String version = "rev' OR '1'='1' --";
        var created = write("POST", "/experiments", planner,
                Map.of("name", name, "scale", "MICRO", "purpose", "TUNING",
                        "startDate", "2026-12-06", "implementationVersion", version), 202);
        long id = created.path("id").asLong();
        assertTrue(id > 0);
        assertEquals(before + 1, count("select count(*) from experiments"));
        assertEquals(name, jdbc.queryForObject("select name from experiments where id=?", String.class, id));
        assertEquals(version, jdbc.queryForObject(
                "select protocol->'request'->>'implementationVersion' from experiments where id=?", String.class, id));
        assertEquals(15L, count("select count(*) from sim_runs r join scenarios s on s.id=r.scenario_id where s.experiment_id=?", id));
        assertEquals(15L, count("""
                select count(*) from sim_runs r join scenarios s on s.id=r.scenario_id
                where s.experiment_id=? and r.sim_code_version=?
                """, id, version));

        // Wait for the worker before closing the isolated database. Simulation quality metrics
        // are not asserted here; the test only checks input persistence and successful execution.
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(90);
        long terminal;
        do {
            terminal = count("""
                    select count(*) from sim_runs r join scenarios s on s.id=r.scenario_id
                    where s.experiment_id=? and r.status in ('completed','failed')
                    """, id);
            if (terminal == 15L) break;
            Thread.sleep(150);
        } while (System.nanoTime() < until);
        assertEquals(15L, terminal, "MICRO test experiment did not finish in time");
        assertEquals(0L, count("""
                select count(*) from sim_runs r join scenarios s on s.id=r.scenario_id
                where s.experiment_id=? and r.status='failed'
                """, id));
        assertEquals(name, request("GET", "/experiments/" + id, planner, null, 200)
                .path("experiment").path("name").asText());
    }

    private String createTestAccount(String login, String role) {
        String hash = app.getBean(PasswordEncoder.class).encode(validPassword);
        long id = jdbc.queryForObject("""
                insert into users (login, full_name, password_hash, role)
                values (?, ?, ?, ?::user_role) returning id
                """, Long.class, login, "SQL regression fixture", hash, role);
        var user = app.getBean(UserRepository.class).findById(id).orElseThrow();
        return app.getBean(JwtService.class).generateToken(user);
    }

    private long product(long warehouse, String sku, String name) throws Exception {
        return write("POST", "/products", planner, productInput(warehouse, sku, name), 201).path("id").asLong();
    }

    private long batch(long productId, String code) throws Exception {
        return write("POST", "/batches", operator, batchInput(productId, code), 201).path("id").asLong();
    }

    private static Map<String, Object> productInput(long warehouse, String sku, String name) {
        return Map.of("warehouseId", warehouse, "sku", sku, "name", name, "lengthMm", 100,
                "widthMm", 100, "heightMm", 100, "unitWeightKg", 1, "outboundFlow", "PICKING");
    }

    private static Map<String, Object> batchInput(long product, String code) {
        return Map.of("productId", product, "batchCode", code, "quantity", 1, "receivingDate", "2026-12-01");
    }

    private static Map<String, Object> zoneInput(String code, String name) {
        return Map.of("code", code, "name", name, "tierToPicking", "FAST", "tierToShipping", "FAST");
    }

    private static Map<String, Object> locationInput(long zoneId, String code, int distance) {
        return Map.ofEntries(Map.entry("zoneId", zoneId), Map.entry("code", code),
                Map.entry("capacityDm3", 100), Map.entry("maxWeightKg", 100),
                Map.entry("maxLengthMm", 1000), Map.entry("maxWidthMm", 1000), Map.entry("maxHeightMm", 1000),
                Map.entry("distanceToReceivingM", distance), Map.entry("distanceToPickingM", distance),
                Map.entry("distanceToShippingM", distance), Map.entry("active", true));
    }

    private long count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private JsonNode write(String method, String path, String token, Map<String, Object> payload, int expected)
            throws Exception {
        return request(method, path, token, payload, expected);
    }

    private JsonNode request(String method, String path, String token, Map<String, Object> payload, int expected)
            throws Exception {
        var builder = HttpRequest.newBuilder(URI.create(base + path))
                .header("Accept", "application/json").timeout(Duration.ofSeconds(60));
        if (token != null) builder.header("Authorization", "Bearer " + token);
        if (payload == null) builder.method(method, HttpRequest.BodyPublishers.noBody());
        else builder.header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload)));
        var response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        // Do not include bodies or credentials in failures, even if an authentication regression occurs.
        assertEquals(expected, response.statusCode(), method + " " + path);
        if (expected >= 400) {
            if (!response.body().isBlank()) {
                var error = mapper.readTree(response.body());
                assertFalse(error.has("accessToken"), "Rejected request must not issue a token");
            }
            return null;
        }
        return mapper.readTree(response.body());
    }
}
