package io.oncalllens.e2e;

import io.modelcontextprotocol.client.McpSyncClient;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("nightly")
class NightlySoakE2eTest {
    @Test
    void tenMinuteMixedCallsDoNotLeakThreadsOrHeap() throws Exception {
        Path data = E2eSupport.work("nightly-soak");
        Path config = E2eSupport.write(data, "demo.yaml", E2eSupport.demoYaml(data, false));
        int port = E2eSupport.freePort();
        Process server = McpSupport.startHttp(config, port, Map.of(), true);
        McpSyncClient client = McpSupport.http(port, null);
        try {
            long startThreads = threadCount(server.pid());
            long startRss = rssKb(server.pid());
            Instant deadline = Instant.now().plus(Duration.ofMinutes(10));
            int calls = 0;
            while (Instant.now().isBefore(deadline)) {
                McpSupport.call(client, "list_active_alerts", Map.of("limit", 5));
                McpSupport.call(client, "kb_search", Map.of("query", "redis", "limit", 3));
                McpSupport.call(client, "correlate_incident", Map.of("service", "checkout-api", "incidentId", "INC-4821"));
                calls += 3;
            }
            long endThreads = threadCount(server.pid());
            long endRss = rssKb(server.pid());
            assertTrue(calls > 30, "soak made too few calls: " + calls);
            assertTrue(endThreads <= startThreads + 20, "threads grew from " + startThreads + " to " + endThreads);
            assertTrue(endRss <= startRss + 256_000, "rss grew from " + startRss + "KB to " + endRss + "KB");
        } finally {
            McpSupport.close(client);
            McpSupport.stop(server);
        }
    }

    @Test
    void fiftyThousandKnowledgeChunksStaySearchable() throws Exception {
        Path data = E2eSupport.work("nightly-kb");
        Path kb = data.resolve("kb");
        Files.createDirectories(kb);
        for (int i = 0; i < 50_000; i++) {
            Files.writeString(kb.resolve("n" + i + ".md"), "# note " + i + "\ncheckout redis pool token-" + i + "\n");
        }
        Path config = E2eSupport.write(data, "cfg.yaml", """
                demo: false
                dataDir: %s
                kb:
                  paths: [%s]
                  embeddingProvider: hash
                  ingestOnStart: true
                  includeConfluence: false
                """.formatted(data.toAbsolutePath(), kb.toAbsolutePath()));
        long started = System.nanoTime();
        McpSyncClient client = McpSupport.stdio(config, true, Map.of(), Duration.ofMinutes(15));
        long ingestMs = Duration.ofNanos(System.nanoTime() - started).toMillis();
        try {
            long searchStarted = System.nanoTime();
            String hit = McpSupport.call(client, "kb_search", Map.of("query", "token-49999", "limit", 3));
            long searchMs = Duration.ofNanos(System.nanoTime() - searchStarted).toMillis();
            assertTrue(hit.contains("token-49999") || hit.contains("n49999"), hit);
            assertTrue(ingestMs < 15 * 60_000, "ingest took " + ingestMs + "ms");
            assertTrue(searchMs < 15_000, "search took " + searchMs + "ms");
        } finally {
            McpSupport.close(client);
        }
    }

    private static long threadCount(long pid) throws Exception {
        Path status = Path.of("/proc", Long.toString(pid), "status");
        for (String line : Files.readAllLines(status)) {
            if (line.startsWith("Threads:")) {
                return Long.parseLong(line.substring("Threads:".length()).trim());
            }
        }
        return ManagementFactory.getThreadMXBean().getThreadCount();
    }

    private static long rssKb(long pid) throws Exception {
        for (String line : Files.readAllLines(Path.of("/proc", Long.toString(pid), "status"))) {
            if (line.startsWith("VmRSS:")) {
                return Long.parseLong(line.replaceAll("[^0-9]", ""));
            }
        }
        return 0;
    }
}
