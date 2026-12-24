package com.warehouse.slotting.tracing;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.protobuf.ByteString;
import com.sun.net.httpserver.HttpServer;
import com.warehouse.slotting.WarehouseSlottingApplication;
import com.warehouse.slotting.repository.UserRepository;
import com.warehouse.slotting.security.JwtService;
import com.warehouse.slotting.support.WarehouseTestDatabase;
import io.opentelemetry.proto.collector.trace.v1.ExportTraceServiceRequest;
import io.opentelemetry.proto.trace.v1.Span;
import io.opentelemetry.proto.trace.v1.Status;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

/** Genuine HTTP requests, Flyway/PostgreSQL and Boot's OTLP exporter; no external collector needed. */
class DistributedTracingPostgresTest {
    private static final String PARENT = "1234567890abcdef";
    private static final String PRIVATE_MARKER = "trace-private-marker";

    @Test
    void exportsCorrelatedHttpBusinessCacheAndAsyncImportSpansWithoutPayloads() throws Exception {
        var received = new CopyOnWriteArrayList<ExportTraceServiceRequest>();
        HttpServer collector = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        collector.createContext("/v1/traces", exchange -> {
            try {
                assertEquals("POST", exchange.getRequestMethod());
                received.add(ExportTraceServiceRequest.parseFrom(exchange.getRequestBody()));
                exchange.getResponseHeaders().set("Content-Type", "application/x-protobuf");
                exchange.sendResponseHeaders(200, 0);
            } finally {
                exchange.close();
            }
        });
        collector.start();
        Logger recommendationLogger = (Logger) LoggerFactory.getLogger(
                "com.warehouse.slotting.controller.RecommendationController");
        Logger importLogger = (Logger) LoggerFactory.getLogger("com.warehouse.slotting.dataimport.ProductImportService");
        var logs = new ListAppender<ILoggingEvent>() {
            @Override
            protected void append(ILoggingEvent event) {
                event.prepareForDeferredProcessing();
                super.append(event);
            }
        };
        try (var db = WarehouseTestDatabase.start();
             var app = start(db, collector.getAddress().getPort());
             var client = HttpClient.newHttpClient()) {
            // Boot initializes/resets logging during application startup.
            logs.start();
            recommendationLogger.addAppender(logs);
            importLogger.addAppender(logs);
            JdbcTemplate jdbc = db.jdbc();
            long wh = db.warehouse("Trace test warehouse");
            long batch = seed(jdbc, wh);
            String operator = token(app, jdbc, "trace-operator", "operator");
            String planner = token(app, jdbc, "trace-planner", "planner");
            int port = ((ServletWebServerApplicationContext) app).getWebServer().getPort();
            String base = "http://127.0.0.1:" + port;
            String endpoint = base + "/api/recommendations/batches/" + batch + "?topN=5&strategy=weighted_score";
            String miss = traceId(), hit = traceId(), error = traceId(), imported = traceId();

            var first = get(client, endpoint, operator, miss);
            assertEquals(200, first.statusCode(), first.body());
            assertEquals(1, app.getBean(ObjectMapper.class).readTree(first.body()).path("feasibleCount").asInt());
            var second = get(client, endpoint, operator, hit);
            assertEquals(200, second.statusCode());
            assertEquals(first.body(), second.body());
            var rejected = get(client, base + "/api/recommendations/batches/" + batch + "?strategy=" + PRIVATE_MARKER,
                    operator, error);
            assertEquals(400, rejected.statusCode());

            String boundary = "WarehouseTraceFixture";
            String csv = "sku,name,length_mm,width_mm,height_mm,unit_weight_kg,outbound_flow,compat_group_code,shelf_life_days\n"
                    + "TRACE-CSV," + PRIVATE_MARKER + ",100,100,100,0.250,picking,,180\n";
            String multipart = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"warehouseId\"\r\n\r\n"
                    + wh + "\r\n--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\""
                    + PRIVATE_MARKER + ".csv\"\r\nContent-Type: text/csv\r\n\r\n" + csv
                    + "\r\n--" + boundary + "--\r\n";
            var accepted = client.send(request(base + "/api/imports/products", planner, imported)
                            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                            .POST(HttpRequest.BodyPublishers.ofString(multipart)).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(202, accepted.statusCode(), accepted.body());
            long job = app.getBean(ObjectMapper.class).readTree(accepted.body()).path("id").asLong();
            await(() -> "completed".equals(jdbc.queryForObject(
                    "select status::text from import_jobs where id=?", String.class, job)), "import completion");

            await(() -> has(received, miss, "warehouse.db.strategy_config") && has(received, hit, "warehouse.config.load")
                    && has(received, error, "warehouse.recommendation") && has(received, imported, "warehouse.import.process")
                    && serverExists(received, miss) && serverExists(received, hit) && serverExists(received, error)
                    && serverExists(received, imported), "OTLP export of all four traces");

            var m = spans(received, miss);
            var h = spans(received, hit);
            var e = spans(received, error);
            var i = spans(received, imported);
            // Server span continues W3C incoming context; child spans reflect real service boundaries.
            Span server = server(m);
            assertEquals(PARENT, hex(server.getParentSpanId()));
            Span recommendation = named(m, "warehouse.recommendation");
            assertDescendant(m, server, recommendation);
            assertChild(recommendation, named(m, "warehouse.db.candidates"));
            assertChild(recommendation, named(m, "warehouse.constraints.filter"));
            Span ranking = named(m, "warehouse.rank.weighted_score");
            assertChild(recommendation, ranking);
            Span config = named(m, "warehouse.config.load");
            assertChild(ranking, config);
            assertChild(config, named(m, "warehouse.db.strategy_config"));
            assertChild(named(h, "warehouse.rank.weighted_score"), named(h, "warehouse.config.load"));
            assertFalse(h.stream().anyMatch(span -> span.getName().equals("warehouse.db.strategy_config")));
            assertEquals(Status.StatusCode.STATUS_CODE_ERROR, named(e, "warehouse.recommendation").getStatus().getCode());
            assertEquals(PARENT, hex(server(i).getParentSpanId()));
            Span submission = named(i, "warehouse.import.submit");
            assertDescendant(i, server(i), submission);
            Span worker = named(i, "warehouse.import.process");
            assertChild(submission, worker);

            assertTrue(logs.list.stream().anyMatch(log -> miss.equals(log.getMDCPropertyMap().get("traceId"))
                    && m.stream().anyMatch(span -> hex(span.getSpanId()).equals(log.getMDCPropertyMap().get("spanId")))));
            assertTrue(logs.list.stream().anyMatch(log -> imported.equals(log.getMDCPropertyMap().get("traceId"))
                    && hex(worker.getSpanId()).equals(log.getMDCPropertyMap().get("spanId"))));
            assertTrue(received.stream().flatMap(r -> r.getResourceSpansList().stream())
                    .flatMap(r -> r.getResource().getAttributesList().stream())
                    .anyMatch(a -> a.getKey().equals("service.name")
                            && a.getValue().getStringValue().equals("warehouse-slotting")));

            // Inspect schema-decoded OTLP including event attributes/status. Never copy real credentials into evidence.
            String exported = received.toString();
            assertFalse(exported.contains(PRIVATE_MARKER));
            assertFalse(exported.contains(operator));
            assertFalse(exported.contains(planner));
            assertFalse(exported.contains("http.url"), "Raw URL must not be exported");
            assertFalse(exported.contains("exception.message"), "Business exception messages must not be exported");
            assertFalse(exported.contains("exception.stacktrace"));
            System.out.printf("TRACE_EVIDENCE miss=%s hit=%s error=%s import=%s spans=%d/%d/%d/%d correlated_mdc=true%n",
                    miss, hit, error, imported, m.size(), h.size(), e.size(), i.size());
            // Optional scratch evidence for a separate, local Tempo ingest smoke test; not enabled in CI.
            String capture = System.getProperty("warehouse.test.otlp.capture");
            if (capture != null) {
                Path dir = Files.createDirectories(Path.of(capture));
                int index = 0;
                for (var batchOfSpans : received) {
                    Files.write(dir.resolve("otlp-" + (++index) + ".pb"), batchOfSpans.toByteArray());
                }
            }
        } finally {
            recommendationLogger.detachAppender(logs);
            importLogger.detachAppender(logs);
            logs.stop();
            collector.stop(0);
        }
    }

    @Test
    void disabledTracingKeepsResultsErrorsAndBackgroundExecutionUnchanged() throws Throwable {
        var tracing = WarehouseTracing.disabled();
        assertEquals("result", tracing.observe("warehouse.test", () -> "result"));
        var failure = new IllegalArgumentException("unchanged");
        assertSame(failure, assertThrows(IllegalArgumentException.class,
                () -> tracing.observe("warehouse.test", () -> { throw failure; })));
        Runnable work = () -> { };
        assertSame(work, tracing.background("warehouse.test", work));
        assertDoesNotThrow(() -> tracing.markFailure(failure));
    }

    private static ConfigurableApplicationContext start(WarehouseTestDatabase db, int collectorPort) {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        return new SpringApplicationBuilder(WarehouseSlottingApplication.class)
                .initializers(context -> context.getBeanFactory().registerSingleton("dataSource", db.jdbc().getDataSource()))
                .run("--server.port=0", "--spring.flyway.enabled=false",
                        "--app.jwt.secret=" + Base64.getEncoder().encodeToString(key),
                        "--management.tracing.enabled=true", "--management.tracing.sampling.probability=1.0",
                        "--management.tracing.opentelemetry.export.schedule-delay=100ms",
                        "--management.otlp.tracing.endpoint=http://127.0.0.1:" + collectorPort + "/v1/traces");
    }

    private static long seed(JdbcTemplate jdbc, long wh) {
        long zone = jdbc.queryForObject("""
                insert into zones (warehouse_id, code, name, zone_type, tier_to_picking, tier_to_shipping)
                values (?, 'TRACE-Z', 'Trace Zone', 'storage', 'fast', 'middle') returning id
                """, Long.class, wh);
        jdbc.update("""
                insert into locations (warehouse_id, zone_id, code, volume_capacity_dm3, max_weight_kg,
                    max_length_mm, max_width_mm, max_height_mm, distance_to_receiving_m,
                    distance_to_picking_m, distance_to_shipping_m)
                values (?, ?, 'TRACE-01', 20, 10, 300, 300, 300, 8, 10, 15)
                """, wh, zone);
        long product = jdbc.queryForObject("""
                insert into products (warehouse_id, sku, name, length_mm, width_mm, height_mm,
                    unit_volume_dm3, unit_weight_kg, outbound_flow)
                values (?, 'TRACE-P', 'Trace Product', 100, 100, 100, 1, 0.250, 'picking') returning id
                """, Long.class, wh);
        return jdbc.queryForObject("""
                insert into batches (warehouse_id, product_id, batch_code, quantity, volume_dm3, weight_kg,
                    receiving_date, expiry_date)
                values (?, ?, 'TRACE-B', 1, 1, 0.250, CURRENT_DATE, null) returning id
                """, Long.class, wh, product);
    }

    private static String token(ConfigurableApplicationContext app, JdbcTemplate jdbc, String login, String role) {
        String hash = app.getBean(PasswordEncoder.class).encode(UUID.randomUUID().toString());
        long id = jdbc.queryForObject("""
                insert into users (login, full_name, password_hash, role)
                values (?, 'Trace Test', ?, ?::user_role) returning id
                """, Long.class, login, hash, role);
        return app.getBean(JwtService.class).generateToken(app.getBean(UserRepository.class).findById(id).orElseThrow());
    }

    private static String traceId() { return UUID.randomUUID().toString().replace("-", ""); }
    private static String hex(ByteString value) { return HexFormat.of().formatHex(value.toByteArray()); }
    private static HttpRequest.Builder request(String url, String jwt, String trace) {
        return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + jwt).header("traceparent", "00-" + trace + "-" + PARENT + "-01");
    }
    private static HttpResponse<String> get(HttpClient client, String url, String jwt, String trace) throws Exception {
        return client.send(request(url, jwt, trace).GET().build(), HttpResponse.BodyHandlers.ofString());
    }
    private static List<Span> spans(List<ExportTraceServiceRequest> requests, String trace) {
        return requests.stream().flatMap(r -> r.getResourceSpansList().stream())
                .flatMap(r -> r.getScopeSpansList().stream()).flatMap(s -> s.getSpansList().stream())
                .filter(s -> trace.equals(hex(s.getTraceId()))).toList();
    }
    private static boolean has(List<ExportTraceServiceRequest> requests, String trace, String name) {
        return spans(requests, trace).stream().anyMatch(s -> name.equals(s.getName()));
    }
    private static boolean serverExists(List<ExportTraceServiceRequest> requests, String trace) {
        return spans(requests, trace).stream().anyMatch(s -> s.getKind() == Span.SpanKind.SPAN_KIND_SERVER);
    }
    private static Span server(List<Span> spans) {
        return spans.stream().filter(s -> s.getKind() == Span.SpanKind.SPAN_KIND_SERVER).findFirst().orElseThrow();
    }
    private static Span named(List<Span> spans, String name) {
        return spans.stream().filter(s -> name.equals(s.getName())).findFirst()
                .orElseThrow(() -> new AssertionError("Missing span " + name + "; got " + spans.stream().map(Span::getName).toList()));
    }
    // Spring Security may contribute intermediate spans between the HTTP server and controller/service.
    private static void assertDescendant(List<Span> spans, Span ancestor, Span child) {
        assertEquals(ancestor.getTraceId(), child.getTraceId());
        var parent = child.getParentSpanId();
        for (int step = 0; step < spans.size(); step++) {
            if (ancestor.getSpanId().equals(parent)) return;
            final ByteString id = parent;
            var next = spans.stream().filter(s -> s.getSpanId().equals(id)).findFirst();
            if (next.isEmpty()) break;
            parent = next.get().getParentSpanId();
        }
        fail(child.getName() + " is not a descendant of " + ancestor.getName());
    }
    private static void assertChild(Span parent, Span child) {
        assertEquals(parent.getTraceId(), child.getTraceId(), child.getName());
        assertEquals(parent.getSpanId(), child.getParentSpanId(), child.getName());
        assertTrue(child.getEndTimeUnixNano() >= child.getStartTimeUnixNano());
    }
    private static void await(BooleanSupplier condition, String reason) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) Thread.sleep(100);
        assertTrue(condition.getAsBoolean(), "Timed out: " + reason);
    }
}
