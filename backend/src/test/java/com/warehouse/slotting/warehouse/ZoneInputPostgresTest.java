package com.warehouse.slotting.warehouse;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.warehouse.slotting.WarehouseSlottingApplication;
import com.warehouse.slotting.repository.UserRepository;
import com.warehouse.slotting.security.JwtService;
import com.warehouse.slotting.support.WarehouseTestDatabase;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.HashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ZoneInputPostgresTest {
    @Test
    void zoneApiKeepsLiteralNamesAndRejectsOversizeInput() throws Exception {
        try (var db = WarehouseTestDatabase.start();
             var context = new SpringApplicationBuilder(WarehouseSlottingApplication.class)
                     .initializers(app -> app.getBeanFactory()
                             .registerSingleton("dataSource", db.jdbc().getDataSource()))
                     .run("--server.port=0", "--spring.flyway.enabled=false",
                             "--app.jwt.secret=MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA=")) {
            long warehouse = db.warehouse("Zone API");
            long manager = db.jdbc().queryForObject("""
                    insert into users (login, full_name, password_hash, role)
                    values ('zone-api', 'Test manager', 'unused-test-hash', 'manager') returning id
                    """, Long.class);
            var user = context.getBean(UserRepository.class).findById(manager).orElseThrow();
            var token = context.getBean(JwtService.class).generateToken(user);
            int port = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
            var path = "http://127.0.0.1:" + port + "/api/warehouses/" + warehouse + "/structure";
            var mapper = context.getBean(ObjectMapper.class);

            try (var client = HttpClient.newHttpClient()) {
                var invalid = create(client, mapper, path, token, "INVALID", "x".repeat(129));
                assertEquals(400, invalid.statusCode(), invalid.body());
                assertTrue(mapper.readTree(invalid.body()).path("message").asText().contains("name"));

                String literal = "Picker's storage; -- <b data-test-marker>zone</b>";
                var created = create(client, mapper, path, token, "SAFE", literal);
                assertEquals(201, created.statusCode(), created.body());
                assertEquals(literal, mapper.readTree(created.body()).path("name").asText());

                long zoneId = mapper.readTree(created.body()).path("id").asLong();
                checkLocationWrite(client, mapper, path, token, zoneId);

                var list = client.send(request(path, token).GET().build(), HttpResponse.BodyHandlers.ofString());
                assertEquals(200, list.statusCode(), list.body());
                var zones = mapper.readTree(list.body()).path("zones");
                assertEquals(1, zones.size());
                assertEquals(literal, zones.get(0).path("name").asText());
            }
        }
    }

    private static void checkLocationWrite(HttpClient client, ObjectMapper mapper, String path,
                                           String token, long zoneId) throws Exception {
        var payload = new HashMap<>(Map.ofEntries(
                Map.entry("zoneId", zoneId), Map.entry("capacityDm3", 100), Map.entry("maxWeightKg", 100),
                Map.entry("maxLengthMm", 1000), Map.entry("maxWidthMm", 1000), Map.entry("maxHeightMm", 1000),
                Map.entry("distanceToReceivingM", 1), Map.entry("distanceToPickingM", 2),
                Map.entry("distanceToShippingM", 3), Map.entry("active", true)));
        payload.put("code", "x".repeat(33));
        var invalid = locationWrite(client, mapper, path + "/locations", token, "POST", payload);
        assertEquals(400, invalid.statusCode(), invalid.body());
        assertTrue(mapper.readTree(invalid.body()).path("message").asText().contains("code"));
        var empty = client.send(request(path, token).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, empty.statusCode(), empty.body());
        assertTrue(mapper.readTree(empty.body()).path("locations").isEmpty());

        payload.put("code", "A'<b>1</b>");
        var created = locationWrite(client, mapper, path + "/locations", token, "POST", payload);
        assertEquals(201, created.statusCode(), created.body());
        var location = mapper.readTree(created.body());
        assertEquals("A'<b>1</b>", location.path("code").asText());

        payload.put("code", "B'<b>2</b>");
        payload.put("version", location.path("version").asLong());
        var updated = locationWrite(client, mapper, path + "/locations/" + location.path("id").asLong(),
                token, "PUT", payload);
        assertEquals(200, updated.statusCode(), updated.body());
        var list = client.send(request(path, token).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, list.statusCode(), list.body());
        var locations = mapper.readTree(list.body()).path("locations");
        assertEquals(1, locations.size());
        assertEquals("B'<b>2</b>", locations.get(0).path("code").asText());
    }

    private static HttpResponse<String> locationWrite(HttpClient client, ObjectMapper mapper, String url,
                                                     String token, String method, Map<String, ?> payload)
            throws Exception {
        return client.send(request(url, token).header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload))).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> create(HttpClient client, ObjectMapper mapper, String path,
                                               String token, String code, String name) throws Exception {
        var body = mapper.writeValueAsString(Map.of("code", code, "name", name,
                "tierToPicking", "FAST", "tierToShipping", "FAST"));
        return client.send(request(path + "/zones", token).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpRequest.Builder request(String url, String token) {
        return HttpRequest.newBuilder(URI.create(url)).header("Authorization", "Bearer " + token)
                .timeout(java.time.Duration.ofSeconds(15));
    }
}
