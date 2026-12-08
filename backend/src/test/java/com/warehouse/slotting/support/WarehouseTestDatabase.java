package com.warehouse.slotting.support;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

public final class WarehouseTestDatabase implements AutoCloseable {
    private final PostgreSQLContainer<?> container;
    private final JdbcTemplate admin;
    private final String schema;
    private final JdbcTemplate jdbc;

    private WarehouseTestDatabase(PostgreSQLContainer<?> container, String url, String user, String password) {
        this.container = container;
        admin = new JdbcTemplate(new DriverManagerDataSource(url, user, password));
        schema = "warehouse_test_" + UUID.randomUUID().toString().replace("-", "");
        admin.execute("create schema " + schema + " authorization warehouse_owner");
        try {
            var dataSource = new DriverManagerDataSource(url, user, password);
            dataSource.setSchema(schema);
            Flyway.configure().dataSource(dataSource).defaultSchema(schema).load().migrate();
            jdbc = new JdbcTemplate(dataSource);
        } catch (RuntimeException ex) {
            admin.execute("drop schema " + schema + " cascade");
            throw ex;
        }
    }

    public static WarehouseTestDatabase start() {
        String url = System.getenv("WAREHOUSE_TEST_DB_URL");
        if (url != null && !url.isBlank()) {
            return new WarehouseTestDatabase(null, url, System.getenv("WAREHOUSE_TEST_DB_USER"),
                    System.getenv("WAREHOUSE_TEST_DB_PASSWORD"));
        }
        assumeTrue(DockerClientFactory.instance().isDockerAvailable(), "Requires Docker or WAREHOUSE_TEST_DB_URL");
        var container = new PostgreSQLContainer<>("postgres:17-alpine")
                .withUsername("warehouse_owner");
        try {
            container.start();
            return new WarehouseTestDatabase(container, container.getJdbcUrl(), container.getUsername(),
                    container.getPassword());
        } catch (RuntimeException ex) {
            container.close();
            throw ex;
        }
    }

    public JdbcTemplate jdbc() {
        return jdbc;
    }

    public long warehouse(String name) {
        return jdbc.queryForObject("insert into warehouses (name) values (?) returning id", Long.class, name);
    }

    @Override
    public void close() {
        if (container != null) {
            container.close();
        } else {
            admin.execute("drop schema " + schema + " cascade");
        }
    }
}
