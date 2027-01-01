package io.oncalllens.e2e;

import io.modelcontextprotocol.client.McpSyncClient;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("postgres")
class PostgresAuditE2eTest {
    @Test
    void postgresAuditIsAppendOnlyAndAcceptsConcurrentWrites() throws Exception {
        try (PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"))
                .withDatabaseName("oncalllens")
                .withUsername("oncalllens")
                .withPassword("oncalllens")) {
            postgres.start();
            Path data = E2eSupport.work("pg-audit");
            int port = E2eSupport.freePort();
            Path config = E2eSupport.write(data, "cfg.yaml", """
                    demo: true
                    transport: http
                    http:
                      host: 127.0.0.1
                      port: %d
                    dataDir: %s
                    kb:
                      embeddingProvider: hash
                      storage: postgres
                      postgres:
                        url: %s
                        user: oncalllens
                        password: oncalllens
                    security:
                      audit:
                        enabled: true
                        storage: postgres
                        postgres:
                          url: %s
                          user: oncalllens
                          password: oncalllens
                    """.formatted(port, data.toAbsolutePath(), postgres.getJdbcUrl(), postgres.getJdbcUrl()));
            Process server = McpSupport.startHttp(config, port, Map.of(), true);
            try {
                ExecutorService pool = Executors.newFixedThreadPool(4);
                Future<?>[] futures = new Future<?>[8];
                for (int i = 0; i < futures.length; i++) {
                    futures[i] = pool.submit(() -> {
                        McpSyncClient client = McpSupport.http(port, null);
                        try {
                            McpSupport.call(client, "list_connectors", Map.of());
                        } finally {
                            McpSupport.close(client);
                        }
                    });
                }
                for (Future<?> future : futures) {
                    future.get();
                }
                pool.shutdownNow();
                try (Connection connection = DriverManager.getConnection(postgres.getJdbcUrl(), "oncalllens", "oncalllens");
                     Statement statement = connection.createStatement();
                     ResultSet rs = statement.executeQuery("SELECT COUNT(*) FROM audit_log")) {
                    assertTrue(rs.next());
                    assertTrue(rs.getInt(1) >= 8, "expected concurrent audit rows");
                }
                try (Connection connection = DriverManager.getConnection(postgres.getJdbcUrl(), "oncalllens", "oncalllens");
                     Statement statement = connection.createStatement()) {
                    assertThrows(Exception.class, () -> statement.executeUpdate("DELETE FROM audit_log"));
                    assertThrows(Exception.class, () -> statement.executeUpdate("UPDATE audit_log SET status='tampered'"));
                }
            } finally {
                McpSupport.stop(server);
            }
        }
    }
}
