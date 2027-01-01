package io.oncalllens.e2e;

import io.modelcontextprotocol.client.McpSyncClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("concurrency")
@Tag("http")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ConcurrencyE2eTest {
    private Process server;
    private int port;

    @BeforeAll
    void start() throws Exception {
        Path data = E2eSupport.work("concurrency");
        port = E2eSupport.freePort();
        Path config = E2eSupport.write(data, "http.yaml", E2eSupport.demoYaml(data, false) + """
                transport: http
                http:
                  host: 127.0.0.1
                  port: %d
                """.formatted(port));
        server = McpSupport.startHttp(config, port, Map.of(), true);
    }

    @AfterAll
    void stop() {
        McpSupport.stop(server);
    }

    @Test
    void parallelHttpToolCallsSucceed() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<String>> futures = new ArrayList<>();
            for (int i = 0; i < 16; i++) {
                futures.add(pool.submit(() -> {
                    McpSyncClient client = McpSupport.http(port, null);
                    try {
                        return McpSupport.call(client, "list_active_alerts", Map.of("service", "checkout-api"));
                    } finally {
                        McpSupport.close(client);
                    }
                }));
            }
            for (Future<String> future : futures) {
                String body = future.get();
                assertTrue(body.contains("checkout-api") || body.contains("PD-4821"), body);
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
