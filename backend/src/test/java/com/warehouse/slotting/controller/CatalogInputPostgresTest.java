package com.warehouse.slotting.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.warehouse.slotting.WarehouseSlottingApplication;
import com.warehouse.slotting.repository.UserRepository;
import com.warehouse.slotting.security.JwtService;
import com.warehouse.slotting.support.WarehouseTestDatabase;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** NFR3: authenticated HTTP validation against an isolated, migrated PostgreSQL schema. */
class CatalogInputPostgresTest {

    @Test
    void productAndBatchWritesRejectInvalidInputsAndPreserveStoredData() throws Exception {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        try (var db = WarehouseTestDatabase.start();
             var app = new SpringApplicationBuilder(WarehouseSlottingApplication.class)
                     .initializers(context -> context.getBeanFactory()
                             .registerSingleton("dataSource", db.jdbc().getDataSource()))
                     .run("--server.port=0", "--spring.flyway.enabled=false",
                             "--app.jwt.secret=" + Base64.getEncoder().encodeToString(key));
             var client = HttpClient.newHttpClient()) {
            JdbcTemplate jdbc = db.jdbc();
            long warehouse = db.warehouse("Catalog input validation");
            String planner = token(app, jdbc, "catalog-test-planner", "planner");
            String operator = token(app, jdbc, "catalog-test-operator", "operator");
            int port = ((ServletWebServerApplicationContext) app).getWebServer().getPort();
            var api = new CatalogApi(client, app.getBean(ObjectMapper.class), "http://127.0.0.1:" + port + "/api");

            // The schema permits one live warehouse; use a simulation warehouse to verify isolation.
            long otherWarehouse = jdbc.queryForObject(
                    "insert into warehouses (name, kind) values (?, 'simulation') returning id",
                    Long.class, "Other group warehouse");
            verifyCompatibilityGroups(api, jdbc, warehouse, otherWarehouse, planner, operator);
            long productId = verifyProducts(api, jdbc, warehouse, planner);
            long heavyId = api.write("POST", "/products", planner,
                    product(warehouse, "HEAVY", "Heavy product", 100, 100, 100, new BigDecimal("10.000")), 201)
                    .path("id").asLong();
            long tinyId = api.write("POST", "/products", planner,
                    product(warehouse, "TINY", "Tiny product", 1, 1, 1, new BigDecimal("1.000")), 201)
                    .path("id").asLong();

            verifyBatches(api, jdbc, warehouse, operator, productId, heavyId, tinyId);
        }
    }

    private static void verifyCompatibilityGroups(CatalogApi api, JdbcTemplate jdbc, long warehouse,
                                                  long otherWarehouse, String planner, String operator) throws Exception {
        String path = "/warehouses/" + warehouse + "/compatibility-groups";
        assertEquals(0, api.read(path, planner, 200).size());
        jdbc.update("insert into compat_groups (warehouse_id, code, name) values (?, ?, ?)",
                warehouse, "GENERAL", "General goods");
        long foodId = jdbc.queryForObject(
                "insert into compat_groups (warehouse_id, code, name) values (?, ?, ?) returning id",
                Long.class, warehouse, "FOOD", "Food products");
        jdbc.update("insert into compat_groups (warehouse_id, code, name) values (?, ?, ?)",
                otherWarehouse, "OTHER", "Other warehouse group");
        JsonNode groups = api.read(path, planner, 200);
        assertEquals(2, groups.size());
        assertEquals(foodId, groups.get(0).path("id").asLong());
        assertEquals("FOOD", groups.get(0).path("code").asText());
        assertEquals("Food products", groups.get(0).path("name").asText());
        assertEquals("GENERAL", groups.get(1).path("code").asText());
        assertEquals("OTHER", api.read("/warehouses/" + otherWarehouse + "/compatibility-groups",
                planner, 200).get(0).path("code").asText());
        api.read(path, operator, 403);
        api.read("/warehouses/9223372036854775807/compatibility-groups", planner, 404);
    }

    private static long verifyProducts(CatalogApi api, JdbcTemplate jdbc, long warehouse, String planner)
            throws Exception {
        String sku = "S".repeat(64);
        String name = ("Picker's " + "N".repeat(246));
        assertEquals(255, name.length());
        var valid = product(warehouse, sku, name, 200, 200, 100, new BigDecimal("1.500"));

        List<Map<String, Object>> invalidEdits = List.of(
                Map.of("sku", "S".repeat(65)),
                Map.of("sku", " "),
                Map.of("name", "N".repeat(256)),
                Map.of("name", " "),
                Map.of("lengthMm", 0),
                Map.of("compatibilityGroupId", 0L),
                Map.of("shelfLifeDays", 0),
                Map.of("unitWeightKg", BigDecimal.ZERO),
                Map.of("unitWeightKg", new BigDecimal("1.2345")),
                Map.of("unitWeightKg", new BigDecimal("10000000")),
                Map.of("lengthMm", 100_000, "widthMm", 100_000, "heightMm", 10_000)
        );
        api.write("POST", "/products", planner, with(valid, Map.of("warehouseId", 0L)), 400);
        for (var changes : invalidEdits) {
            api.write("POST", "/products", planner, with(valid, changes), 400);
        }
        assertEquals(0L, jdbc.queryForObject("select count(*) from products where warehouse_id=?",
                Long.class, warehouse));

        var created = api.write("POST", "/products", planner, valid, 201);
        long id = created.path("id").asLong();
        assertEquals(sku, created.path("sku").asText());
        assertEquals(name, created.path("name").asText());

        Map<String, Object> edit = new HashMap<>(valid);
        edit.remove("warehouseId");
        edit.put("sku", "U".repeat(64));
        edit.put("name", "Edited " + "N".repeat(248));
        assertEquals(255, ((String) edit.get("name")).length());
        var before = jdbc.queryForMap("select * from products where id=?", id);
        for (var changes : invalidEdits) {
            api.write("PUT", "/products/" + id, planner, with(edit, changes), 400);
        }
        assertEquals(before, jdbc.queryForMap("select * from products where id=?", id));

        var updated = api.write("PUT", "/products/" + id, planner, edit, 200);
        assertEquals(id, updated.path("id").asLong());
        assertEquals(edit.get("sku"), updated.path("sku").asText());
        assertEquals(edit.get("name"), updated.path("name").asText());
        assertEquals(edit.get("name"), jdbc.queryForObject("select name from products where id=?", String.class, id));
        assertEquals(1L, jdbc.queryForObject("select count(*) from products where warehouse_id=?",
                Long.class, warehouse));
        return id;
    }

    private static void verifyBatches(CatalogApi api, JdbcTemplate jdbc, long warehouse, String operator,
                                      long productId, long heavyId, long tinyId) throws Exception {
        String code = "B".repeat(64);
        Map<String, Object> valid = Map.of("productId", productId, "batchCode", code, "quantity", 2,
                "receivingDate", "2026-12-01", "expiryDate", "2027-01-01");
        List<Map<String, Object>> invalid = List.of(
                Map.of("productId", 0L),
                Map.of("batchCode", "B".repeat(65)),
                Map.of("batchCode", " "),
                Map.of("quantity", 0),
                Map.of("expiryDate", "2026-12-01"),
                // 4 dm³ * 250,000,000 = 1,000,000,000 dm³ (outside numeric(12,3)).
                Map.of("quantity", 250_000_000),
                // 10 kg * 100,000,000 = 1,000,000,000 kg; the volume is still representable.
                Map.of("productId", heavyId, "quantity", 100_000_000),
                // 1 mm³ * 1 rounds to 0.000 dm³.
                Map.of("productId", tinyId, "quantity", 1)
        );
        for (var changes : invalid) {
            api.write("POST", "/batches", operator, with(valid, changes), 400);
        }
        assertEquals(0L, jdbc.queryForObject("select count(*) from batches where warehouse_id=?",
                Long.class, warehouse));

        var created = api.write("POST", "/batches", operator, valid, 201);
        long id = created.path("id").asLong();
        assertEquals(code, created.path("batchCode").asText());
        var edit = with(valid, Map.of("batchCode", "E".repeat(64), "quantity", 3));
        var before = jdbc.queryForMap("select * from batches where id=?", id);
        for (var changes : invalid) {
            api.write("PUT", "/batches/" + id, operator, with(edit, changes), 400);
        }
        assertEquals(before, jdbc.queryForMap("select * from batches where id=?", id));

        var updated = api.write("PUT", "/batches/" + id, operator, edit, 200);
        assertEquals(id, updated.path("id").asLong());
        assertEquals(edit.get("batchCode"), updated.path("batchCode").asText());
        assertEquals(3, updated.path("quantity").asInt());
        assertEquals(edit.get("batchCode"), jdbc.queryForObject("select batch_code from batches where id=?",
                String.class, id));
        assertEquals(1L, jdbc.queryForObject("select count(*) from batches where warehouse_id=?",
                Long.class, warehouse));
    }

    private static Map<String, Object> product(long warehouse, String sku, String name,
                                               int length, int width, int height, BigDecimal weight) {
        return Map.of("warehouseId", warehouse, "sku", sku, "name", name, "lengthMm", length,
                "widthMm", width, "heightMm", height, "unitWeightKg", weight, "outboundFlow", "PICKING");
    }

    private static Map<String, Object> with(Map<String, Object> source, Map<String, Object> changes) {
        var result = new HashMap<>(source);
        result.putAll(changes);
        return result;
    }

    private static String token(ConfigurableApplicationContext app, JdbcTemplate jdbc, String login, String role) {
        long userId = jdbc.queryForObject("""
                insert into users (login, full_name, password_hash, role)
                values (?, ?, ?, ?::user_role) returning id
                """, Long.class, login, "Test user", "unused-test-hash", role);
        var user = app.getBean(UserRepository.class).findById(userId).orElseThrow();
        return app.getBean(JwtService.class).generateToken(user);
    }

    private record CatalogApi(HttpClient client, ObjectMapper mapper, String base) {
        JsonNode read(String path, String token, int expected) throws Exception {
            var response = client.send(HttpRequest.newBuilder(URI.create(base + path))
                            .header("Authorization", "Bearer " + token)
                            .timeout(Duration.ofSeconds(15)).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(expected, response.statusCode(), () -> path + ": " + response.body());
            return expected < 400 ? mapper.readTree(response.body()) : null;
        }

        JsonNode write(String method, String path, String token, Map<String, Object> payload, int expected)
                throws Exception {
            var response = client.send(HttpRequest.newBuilder(URI.create(base + path))
                            .header("Authorization", "Bearer " + token)
                            .header("Content-Type", "application/json")
                            .timeout(Duration.ofSeconds(15))
                            .method(method, HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload)))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(expected, response.statusCode(),
                    () -> method + " " + path + " with " + payload + ": " + response.body());
            return expected < 400 ? mapper.readTree(response.body()) : null;
        }
    }
}
