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

                var list = client.send(request(path, token).GET().build(), HttpResponse.BodyHandlers.ofString());
                assertEquals(200, list.statusCode(), list.body());
                var zones = mapper.readTree(list.body()).path("zones");
                assertEquals(1, zones.size());
                assertEquals(literal, zones.get(0).path("name").asText());
            }
        }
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
