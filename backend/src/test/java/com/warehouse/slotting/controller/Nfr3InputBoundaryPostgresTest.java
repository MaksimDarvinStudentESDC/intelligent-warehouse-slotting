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

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Final NFR3 boundary regressions for the declared input limits. The actual HTTP
 * endpoints are exercised against a random-port application and isolated PostgreSQL.
 * Do not configure this suite to use the deployed application's database.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Execution(ExecutionMode.SAME_THREAD)
class Nfr3InputBoundaryPostgresTest {
    private WarehouseTestDatabase db;
    private JdbcTemplate jdbc;
    private ConfigurableApplicationContext app;
    private HttpClient client;
    private ObjectMapper mapper;
    private String base, structure;
    private long warehouse;
    private Actor planner, manager, operator, admin;

    private record Actor(long id, String token) {}
    private record Change(String field, Object value) {}

    @BeforeAll
    void start() {
        db = WarehouseTestDatabase.start();
        jdbc = db.jdbc();
        // One LIVE warehouse is permitted by the schema; fixtures are unique to each test.
        warehouse = db.warehouse("NFR3 boundary regression");
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        app = new SpringApplicationBuilder(WarehouseSlottingApplication.class)
                .initializers(context -> context.getBeanFactory().registerSingleton("dataSource", jdbc.getDataSource()))
                .run("--server.port=0", "--spring.flyway.enabled=false",
                        "--app.jwt.secret=" + Base64.getEncoder().encodeToString(key));
        client = HttpClient.newHttpClient();
        mapper = app.getBean(ObjectMapper.class);
        int port = ((ServletWebServerApplicationContext) app).getWebServer().getPort();
        base = "http://127.0.0.1:" + port + "/api";
        structure = "/warehouses/" + warehouse + "/structure";
        planner = createActor("bounds-planner", "planner");
        manager = createActor("bounds-manager", "manager");
        operator = createActor("bounds-operator", "operator");
        admin = createActor("bounds-admin", "admin");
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
    void zoneCreateAndUpdateRejectOutOfRangeFieldsAndAcceptExactLimits() throws Exception {
        String path = structure + "/zones";
        long before = count("select count(*) from zones where warehouse_id=?", warehouse);
        var created = write("POST", path, manager, zone("Z", "N"), 201);
        long id = created.path("id").asLong();
        String original = snapshot("zones", id);
        Map<String, Object> input = zone("BOUND-ZONE-NEW", "New zone");
        var invalid = List.of(new Change("code", null), new Change("code", " "), new Change("code", "x".repeat(33)),
                new Change("name", null), new Change("name", " "), new Change("name", "n".repeat(129)),
                new Change("tierToPicking", null), new Change("tierToPicking", "INVALID"),
                new Change("tierToShipping", null), new Change("tierToShipping", "INVALID"));
        for (Change c : invalid) {
            reject("POST", path, manager, input, c);
            reject("PUT", path + "/" + id, manager, input, c);
            assertEquals(original, snapshot("zones", id), c.field());
        }
        assertEquals(before + 1, count("select count(*) from zones where warehouse_id=?", warehouse));
        String code = "Z".repeat(32);
        String name = "N".repeat(128);
        var updated = write("PUT", path + "/" + id, manager, zone(code, name), 200);
        assertEquals(id, updated.path("id").asLong());
        assertEquals(code, jdbc.queryForObject("select code from zones where id=?", String.class, id));
        assertEquals(name, jdbc.queryForObject("select name from zones where id=?", String.class, id));
        assertEquals(before + 1, count("select count(*) from zones where warehouse_id=?", warehouse));
    }

    @Test
    void locationCreateAndUpdateValidatePrecisionDimensionsDistancesAndVersion() throws Exception {
        long zoneId = createZone("BOUND-LIMITS-Z");
        String path = structure + "/locations";
        long before = count("select count(*) from locations where warehouse_id=?", warehouse);
        var minimum = changed(location(zoneId, "L", 0, false),
                "capacityDm3", decimal("0.001"), "maxWeightKg", decimal("0.001"),
                "maxLengthMm", 1, "maxWidthMm", 1, "maxHeightMm", 1);
        var created = write("POST", path, manager, minimum, 201);
        long id = created.path("id").asLong();
        long version = created.path("version").asLong();
        assertDecimal("0.001", "volume_capacity_dm3", id);
        assertDecimal("0.001", "max_weight_kg", id);
        String original = snapshot("locations", id);
        Map<String, Object> input = changed(location(zoneId, "BOUND-LIMITS-NEW", 0, false), "version", version);
        List<Change> invalid = new ArrayList<>(List.of(
                new Change("code", null), new Change("code", " "), new Change("code", "c".repeat(33)),
                new Change("zoneId", null), new Change("zoneId", 0), new Change("zoneId", -1),
                new Change("zoneId", Long.MAX_VALUE), new Change("active", null), new Change("version", -1)));
        for (String field : List.of("capacityDm3", "maxWeightKg")) {
            for (Object value : List.of(0, -1, decimal("0.0001"), decimal("1000000000.000"))) invalid.add(new Change(field, value));
            invalid.add(new Change(field, null));
        }
        for (String field : List.of("maxLengthMm", "maxWidthMm", "maxHeightMm")) {
            for (Object value : List.of(0, -1, (long) Integer.MAX_VALUE + 1)) invalid.add(new Change(field, value));
            invalid.add(new Change(field, null));
        }
        for (String field : List.of("distanceToReceivingM", "distanceToPickingM", "distanceToShippingM")) {
            for (Object value : List.of(-1, decimal("0.001"), decimal("100000000.00"))) invalid.add(new Change(field, value));
            invalid.add(new Change(field, null));
        }
        for (Change c : invalid) {
            reject("POST", path, manager, input, c);
            reject("PUT", path + "/" + id, manager, input, c);
            assertEquals(original, snapshot("locations", id), c.field());
        }
        reject("PUT", path + "/" + id, manager, input, new Change("version", null));
        write("PUT", path + "/" + id, manager, changed(input, "version", version + 1), 409);
        assertEquals(original, snapshot("locations", id));
        assertEquals(before + 1, count("select count(*) from locations where warehouse_id=?", warehouse));

        String code = "L".repeat(32);
        var maximum = changed(input, "code", code, "capacityDm3", decimal("999999999.999"),
                "maxWeightKg", decimal("999999999.999"), "maxLengthMm", Integer.MAX_VALUE,
                "maxWidthMm", Integer.MAX_VALUE, "maxHeightMm", Integer.MAX_VALUE,
                "distanceToReceivingM", decimal("99999999.99"), "distanceToPickingM", decimal("99999999.99"),
                "distanceToShippingM", decimal("99999999.99"));
        var updated = write("PUT", path + "/" + id, manager, maximum, 200);
        assertEquals(version + 1, updated.path("version").asLong());
        assertDecimal("999999999.999", "volume_capacity_dm3", id);
        assertDecimal("999999999.999", "max_weight_kg", id);
        for (String column : List.of("distance_to_receiving_m", "distance_to_picking_m", "distance_to_shipping_m"))
            assertDecimal("99999999.99", column, id);
        for (String column : List.of("max_length_mm", "max_width_mm", "max_height_mm"))
            assertEquals(Integer.MAX_VALUE, jdbc.queryForObject("select " + column + " from locations where id=?", Integer.class, id));
        assertEquals(code, jdbc.queryForObject("select code from locations where id=?", String.class, id));
        assertEquals(before + 1, count("select count(*) from locations where warehouse_id=?", warehouse));
    }

    @Test
    void locationCapacityCannotFallBelowOccupancyButExactOccupancyIsAllowed() throws Exception {
        long zoneId = createZone("BOUND-OCC-Z");
        var input = location(zoneId, "BOUND-OCC-L", 2, false);
        var created = write("POST", structure + "/locations", manager, input, 201);
        long id = created.path("id").asLong();
        long version = created.path("version").asLong();
        // Controlled occupancy fixture; existing service tests use the same direct assignment.
        jdbc.update("update locations set occupied_volume_dm3=20, occupied_weight_kg=10 where id=?", id);
        String original = snapshot("locations", id);
        String path = structure + "/locations/" + id;
        var edit = changed(input, "version", version);
        write("PUT", path, manager, changed(edit, "capacityDm3", decimal("19.999")), 409);
        assertEquals(original, snapshot("locations", id));
        write("PUT", path, manager, changed(edit, "maxWeightKg", decimal("9.999")), 409);
        assertEquals(original, snapshot("locations", id));
        var updated = write("PUT", path, manager, changed(edit, "capacityDm3", 20, "maxWeightKg", 10), 200);
        assertEquals(version + 1, updated.path("version").asLong());
        assertDecimal("20.000", "volume_capacity_dm3", id);
        assertDecimal("10.000", "max_weight_kg", id);
        assertDecimal("20.000", "occupied_volume_dm3", id);
        assertDecimal("10.000", "occupied_weight_kg", id);
    }

    @Test
    void placementRejectsInvalidIdsForecastAndOverlongReasonWithoutChangingState() throws Exception {
        long zoneId = createZone("BOUND-PLACE-Z");
        write("POST", structure + "/locations", manager, location(zoneId, "BOUND-PLACE-NEAR", 0, true), 201);
        write("POST", structure + "/locations", manager, location(zoneId, "BOUND-PLACE-FAR", 1, true), 201);
        long productId = createProduct("BOUND-PLACE-P");
        long batchId = write("POST", "/batches", operator,
                map("productId", productId, "batchCode", "BOUND-PLACE-B", "quantity", 1, "receivingDate", "2026-12-01"), 201).path("id").asLong();
        var ranked = write("GET", "/recommendations/batches/" + batchId + "?strategy=nearest_feasible&topN=2&forecastDays=90", operator, null, 200)
                .path("recommendations");
        assertEquals(2, ranked.size());
        long best = ranked.get(0).path("locationId").asLong();
        long other = ranked.get(1).path("locationId").asLong();
        assertNotEquals(best, other);
        long version = jdbc.queryForObject("select version from locations where id=?", Long.class, other);
        String originalBatch = snapshot("batches", batchId);
        String originalLocation = snapshot("locations", other);
        String originalBest = snapshot("locations", best);
        long movements = count("select count(*) from stock_movements where warehouse_id=?", warehouse);
        String path = "/placements/confirm";
        String reason = "r".repeat(500);
        var input = map("batchId", batchId, "locationId", other, "locationVersion", version,
                "strategy", "nearest_feasible", "recommendedLocationId", best, "overrideReason", reason, "forecastDays", 90);
        var invalid = List.of(new Change("batchId", null), new Change("batchId", 0), new Change("batchId", -1),
                new Change("locationId", null), new Change("locationId", 0), new Change("locationId", -1),
                new Change("locationVersion", null), new Change("locationVersion", -1),
                new Change("recommendedLocationId", 0), new Change("recommendedLocationId", -1),
                new Change("forecastDays", 0), new Change("forecastDays", 91),
                new Change("strategy", "INVALID"), new Change("overrideReason", null),
                new Change("overrideReason", " "), new Change("overrideReason", "r".repeat(501)));
        for (Change c : invalid) {
            reject("POST", path, operator, input, c);
            assertEquals(originalBatch, snapshot("batches", batchId), c.field());
            assertEquals(originalLocation, snapshot("locations", other), c.field());
            assertEquals(originalBest, snapshot("locations", best), c.field());
            assertEquals(movements, count("select count(*) from stock_movements where warehouse_id=?", warehouse), c.field());
        }
        var placed = write("POST", path, operator, input, 201);
        long movement = placed.path("movementId").asLong();
        assertTrue(movement > 0);
        assertEquals(reason, jdbc.queryForObject("select override_reason from stock_movements where id=?", String.class, movement));
        assertEquals(Boolean.TRUE, jdbc.queryForObject("select is_override from stock_movements where id=?", Boolean.class, movement));
        assertEquals(other, jdbc.queryForObject("select current_location_id from batches where id=?", Long.class, batchId));
        assertEquals(originalBest, snapshot("locations", best));
        assertEquals(movements + 1, count("select count(*) from stock_movements where warehouse_id=?", warehouse));
    }

    @Test
    void accountCreationRejectsInvalidFieldsAndAcceptsExactLengthAndUtf8Limits() throws Exception {
        String path = "/admin/users";
        long before = count("select count(*) from users");
        String valid = UUID.randomUUID().toString();
        var input = map("login", "BOUND-USER-INVALID", "fullName", "Boundary user", "password", valid, "role", "operator");
        var invalid = List.of(new Change("login", null), new Change("login", " "), new Change("login", "a".repeat(65)),
                new Change("fullName", null), new Change("fullName", " "), new Change("fullName", "n".repeat(129)),
                new Change("password", null), new Change("password", " ".repeat(8)), new Change("password", valid.substring(0, 7)),
                new Change("password", "p".repeat(73)), new Change("password", "é".repeat(37)),
                new Change("role", null), new Change("role", "INVALID"));
        for (Change c : invalid) {
            reject("POST", path, admin, input, c);
            assertEquals(before, count("select count(*) from users"), c.field());
        }
        String login = "bound-" + "u".repeat(58);
        String fullName = "N".repeat(128);
        String maxAscii = UUID.randomUUID().toString() + UUID.randomUUID(); // 72 ASCII bytes.
        String multibyte = "é".repeat(36); // Exactly 72 UTF-8 bytes.
        String min = valid.substring(0, 8);
        var max = write("POST", path, admin, changed(input, "login", login, "fullName", fullName, "password", maxAscii), 201);
        assertEquals(login, max.path("login").asText());
        assertEquals(fullName, max.path("fullName").asText());
        assertEquals(fullName, jdbc.queryForObject("select full_name from users where id=?", String.class, max.path("id").asLong()));
        assertFalse(max.has("password"));
        assertFalse(max.has("passwordHash"));
        write("POST", path, admin, changed(input, "login", "bound-byte72", "password", multibyte), 201);
        write("POST", path, admin, changed(input, "login", "bound-min8", "password", min), 201);
        assertEquals(before + 3, count("select count(*) from users"));
        write("POST", "/auth/login", null, map("login", login, "password", maxAscii), 200);
        write("POST", "/auth/login", null, map("login", "bound-byte72", "password", multibyte), 200);
        write("POST", "/auth/login", null, map("login", "bound-min8", "password", min), 200);
        write("POST", path, admin, changed(input, "login", login, "fullName", "Replacement"), 409);
        assertEquals(before + 3, count("select count(*) from users"));
        assertEquals(fullName, jdbc.queryForObject("select full_name from users where id=?", String.class, max.path("id").asLong()));
    }

    @Test
    void loginRejectsBlankOversizeAndOverByteLimitCredentials() throws Exception {
        String password = UUID.randomUUID().toString();
        String login = "bound-login";
        long id = write("POST", "/admin/users", admin, map("login", login, "fullName", "Login boundary fixture",
                "password", password, "role", "planner"), 201).path("id").asLong();
        String original = snapshot("users", id);
        long before = count("select count(*) from users");
        var input = map("login", login, "password", password);
        for (Change c : List.of(new Change("login", null), new Change("login", " "), new Change("login", "a".repeat(65)),
                new Change("password", null), new Change("password", " "), new Change("password", "p".repeat(73)),
                new Change("password", "é".repeat(37)))) {
            reject("POST", "/auth/login", null, input, c);
            assertEquals(original, snapshot("users", id), c.field());
        }
        var success = write("POST", "/auth/login", null, input, 200);
        assertEquals(id, success.path("user").path("id").asLong());
        assertFalse(success.path("accessToken").asText().isBlank());
        assertEquals(before, count("select count(*) from users"));
    }

    @Test
    void experimentRejectsInvalidFieldsBeforeCreatingRunsAndAcceptsExactTextLimits() throws Exception {
        long experiments = count("select count(*) from experiments");
        long scenarios = count("select count(*) from scenarios");
        long runs = count("select count(*) from sim_runs");
        var input = map("name", "Boundary experiment", "scale", "MICRO", "purpose", "TUNING",
                "startDate", "2026-12-06", "implementationVersion", "boundary-test");
        for (Change c : List.of(new Change("name", null), new Change("name", " "), new Change("name", "n".repeat(129)),
                new Change("scale", null), new Change("scale", "INVALID"), new Change("purpose", null),
                new Change("purpose", "TEST"), new Change("purpose", "INVALID"),
                new Change("startDate", null), new Change("startDate", "not-a-date"),
                new Change("implementationVersion", null), new Change("implementationVersion", " "),
                new Change("implementationVersion", "v".repeat(65)))) {
            reject("POST", "/experiments", planner, input, c);
            assertEquals(experiments, count("select count(*) from experiments"), c.field());
            assertEquals(scenarios, count("select count(*) from scenarios"), c.field());
            assertEquals(runs, count("select count(*) from sim_runs"), c.field());
        }
        String name = "N".repeat(128);
        String version = "V".repeat(64);
        long id = write("POST", "/experiments", planner, changed(input, "name", name, "implementationVersion", version), 202).path("id").asLong();
        assertTrue(id > 0);
        assertEquals(name, jdbc.queryForObject("select name from experiments where id=?", String.class, id));
        assertEquals(version, jdbc.queryForObject("select protocol->'request'->>'implementationVersion' from experiments where id=?", String.class, id));
        waitForRuns(id);
        assertEquals(experiments + 1, count("select count(*) from experiments"));
        assertEquals(scenarios + 15, count("select count(*) from scenarios"));
        assertEquals(runs + 15, count("select count(*) from sim_runs"));
        assertEquals(15L, count("select count(*) from sim_runs r join scenarios s on s.id=r.scenario_id where s.experiment_id=? and r.sim_code_version=?", id, version));
    }

    @Test
    void classificationRejectsInvalidSharesDatesAndHorizonAndAcceptsInclusiveBounds() throws Exception {
        long productId = createProduct("BOUND-CLASS-P");
        long before = count("select count(*) from classification_runs where warehouse_id=?", warehouse);
        String path = "/classifications/run";
        LocalDate start = LocalDate.of(2026, 1, 1);
        var input = map("warehouseId", warehouse, "windowStart", start.toString(), "windowEnd", start.plusDays(6).toString(),
                "abcAShare", decimal("0.800"), "abcBShare", decimal("0.150"), "forecastDays", 7);
        for (Change c : List.of(new Change("warehouseId", null), new Change("windowStart", null), new Change("windowEnd", null),
                new Change("windowEnd", start.minusDays(1).toString()), new Change("windowEnd", start.plusDays(3651).toString()),
                new Change("abcAShare", null), new Change("abcBShare", null), new Change("abcAShare", 0),
                new Change("abcBShare", -1), new Change("abcAShare", decimal("0.8001")),
                new Change("abcBShare", decimal("0.200")), new Change("abcBShare", decimal("0.201")),
                new Change("forecastDays", 0), new Change("forecastDays", 91), new Change("forecastDays", decimal("1.5")))) {
            reject("POST", path, planner, input, c);
            assertEquals(before, count("select count(*) from classification_runs where warehouse_id=?", warehouse), c.field());
        }
        write("POST", path, planner, changed(input, "warehouseId", -1), 404);
        assertEquals(before, count("select count(*) from classification_runs where warehouse_id=?", warehouse));
        var minimum = write("POST", path, planner, changed(input, "windowEnd", start.toString(), "forecastDays", 1), 201);
        assertEquals(1, minimum.path("forecastDays").asInt());
        assertTrue(minimum.path("runId").asLong() > 0);
        var maximum = write("POST", path, planner, changed(input, "windowEnd", start.plusDays(3650).toString(),
                "forecastDays", 90, "abcAShare", decimal("0.001"), "abcBShare", decimal("0.998")), 201);
        long id = maximum.path("runId").asLong();
        assertEquals(90, maximum.path("forecastDays").asInt());
        assertEquals(0, decimal("0.001").compareTo(jdbc.queryForObject("select abc_a_share from classification_runs where id=?", BigDecimal.class, id)));
        assertEquals(0, decimal("0.998").compareTo(jdbc.queryForObject("select abc_b_share from classification_runs where id=?", BigDecimal.class, id)));
        assertEquals(start.plusDays(3650).toString(), jdbc.queryForObject("select window_end::text from classification_runs where id=?", String.class, id));
        assertEquals(1L, count("select count(*) from product_classes where classification_run_id=? and product_id=?", id, productId));
        assertEquals(before + 2, count("select count(*) from classification_runs where warehouse_id=?", warehouse));
    }

    @Test
    void archiveRoleChangeAndDeactivationRejectMissingTargetsAndInvalidRole() throws Exception {
        long productId = createProduct("BOUND-ARCHIVE-P");
        String originalProduct = snapshot("products", productId);
        write("POST", "/products/-1/archive", planner, null, 404);
        assertEquals(originalProduct, snapshot("products", productId));
        var archived = write("POST", "/products/" + productId + "/archive", planner, null, 200);
        assertTrue(archived.path("archived").asBoolean());
        assertEquals(Boolean.TRUE, jdbc.queryForObject("select is_archived from products where id=?", Boolean.class, productId));

        long id = createActor("bound-role-target", "operator").id();
        String userPath = "/admin/users/" + id;
        String original = snapshot("users", id);
        String originalAdmin = snapshot("users", admin.id());
        write("PUT", userPath + "/role", admin, map("role", null), 400);
        write("PUT", userPath + "/role", admin, map("role", "INVALID"), 400);
        write("PUT", "/admin/users/-1/role", admin, map("role", "planner"), 404);
        write("POST", "/admin/users/-1/deactivate", admin, null, 404);
        write("PUT", "/admin/users/" + admin.id() + "/role", admin, map("role", "operator"), 409);
        write("POST", "/admin/users/" + admin.id() + "/deactivate", admin, null, 409);
        assertEquals(original, snapshot("users", id));
        assertEquals(originalAdmin, snapshot("users", admin.id()));
        write("PUT", userPath + "/role", admin, map("role", "planner"), 200);
        assertEquals("planner", jdbc.queryForObject("select role::text from users where id=?", String.class, id));
        write("POST", userPath + "/deactivate", admin, null, 200);
        assertEquals(Boolean.FALSE, jdbc.queryForObject("select is_active from users where id=?", Boolean.class, id));
        assertEquals(originalAdmin, snapshot("users", admin.id()));
    }

    private void waitForRuns(long id) throws InterruptedException {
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
        assertEquals(0L, count("select count(*) from sim_runs r join scenarios s on s.id=r.scenario_id where s.experiment_id=? and r.status='failed'", id));
    }

    private Actor createActor(String login, String role) {
        String hash = app.getBean(PasswordEncoder.class).encode(UUID.randomUUID().toString());
        long id = jdbc.queryForObject("""
                insert into users (login, full_name, password_hash, role)
                values (?, ?, ?, ?::user_role) returning id
                """, Long.class, login, "NFR3 boundary fixture", hash, role);
        var user = app.getBean(UserRepository.class).findById(id).orElseThrow();
        return new Actor(id, app.getBean(JwtService.class).generateToken(user));
    }

    private long createZone(String code) throws Exception {
        return write("POST", structure + "/zones", manager, zone(code, "Boundary storage"), 201).path("id").asLong();
    }

    private long createProduct(String sku) throws Exception {
        return write("POST", "/products", planner, map("warehouseId", warehouse, "sku", sku, "name", "Boundary product",
                "lengthMm", 100, "widthMm", 100, "heightMm", 100, "unitWeightKg", 1, "outboundFlow", "PICKING"), 201).path("id").asLong();
    }

    private static Map<String, Object> zone(String code, String name) {
        return map("code", code, "name", name, "tierToPicking", "FAST", "tierToShipping", "MIDDLE");
    }

    private static Map<String, Object> location(long zoneId, String code, int distance, boolean active) {
        return map("zoneId", zoneId, "code", code, "capacityDm3", 100, "maxWeightKg", 100,
                "maxLengthMm", 1000, "maxWidthMm", 1000, "maxHeightMm", 1000,
                "distanceToReceivingM", distance, "distanceToPickingM", distance, "distanceToShippingM", distance, "active", active);
    }

    private static BigDecimal decimal(String value) { return new BigDecimal(value); }

    private void assertDecimal(String expected, String column, long id) {
        assertEquals(0, decimal(expected).compareTo(jdbc.queryForObject("select " + column + " from locations where id=?", BigDecimal.class, id)), column);
    }

    private long count(String sql, Object... args) { return jdbc.queryForObject(sql, Long.class, args); }

    // Table/column identifiers are fixed test constants, never HTTP request data.
    private String snapshot(String table, long id) {
        // Compare an entire-row digest so a failed assertion does not print test password hashes.
        return jdbc.queryForObject("select md5(row_to_json(t)::text) from " + table + " t where id=?", String.class, id);
    }

    private static Map<String, Object> map(Object... pairs) { return changed(Map.of(), pairs); }
    private static Map<String, Object> changed(Map<String, Object> original, Object... pairs) {
        var copy = new HashMap<>(original);
        for (int i = 0; i < pairs.length; i += 2) copy.put((String) pairs[i], pairs[i + 1]);
        return copy;
    }

    private void reject(String method, String path, Actor actor, Map<String, Object> original, Change change) throws Exception {
        request(method, path, actor, changed(original, change.field(), change.value()), 400, change.field());
    }

    private JsonNode write(String method, String path, Actor actor, Map<String, Object> payload, int expected) throws Exception {
        return request(method, path, actor, payload, expected, "");
    }

    private JsonNode request(String method, String path, Actor actor, Map<String, Object> payload, int expected, String field) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create(base + path)).header("Accept", "application/json").timeout(Duration.ofSeconds(60));
        if (actor != null) builder.header("Authorization", "Bearer " + actor.token());
        if (payload == null) builder.method(method, HttpRequest.BodyPublishers.noBody());
        else builder.header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload)));
        var response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        // Avoid printing credentials, JWTs or password hashes in assertion messages.
        assertEquals(expected, response.statusCode(), method + " " + path + (field.isEmpty() ? "" : " field=" + field));
        if (expected >= 400) {
            if ("/auth/login".equals(path) && !response.body().isBlank())
                assertFalse(mapper.readTree(response.body()).has("accessToken"), "Rejected login must not issue an access token");
            return null;
        }
        return mapper.readTree(response.body());
    }
}
