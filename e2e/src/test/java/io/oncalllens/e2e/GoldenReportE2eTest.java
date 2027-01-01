package io.oncalllens.e2e;

import io.modelcontextprotocol.client.McpSyncClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.TestInstance;

import java.nio.file.Files;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("golden")
@Tag("stack")
@Tag("stdio")
@ResourceLock("e2e-stack")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GoldenReportE2eTest {
    private E2eStack stack;
    private McpSyncClient client;

    @BeforeAll
    void start() throws Exception {
        stack = E2eStack.get();
        client = McpSupport.stdio(new ConfigWriter(stack).writeStdioReports(), true);
    }

    @AfterAll
    void stop() {
        McpSupport.close(client);
    }

    @Test
    void incidentReportMatchesNormalisedSnapshot() throws Exception {
        HttpJson.waitUntil("stack signals for golden report", java.time.Duration.ofSeconds(40), () -> {
            try {
                String probe = McpSupport.call(client, "generate_incident_report", Map.of(
                        "incidentId", "PINC4821",
                        "service", "checkout-api",
                        "windowMinutes", 90,
                        "channel", "inc-4821",
                        "format", "json"));
                return probe.contains("Prometheus snapshot") && probe.contains("RedisTimeoutException");
            } catch (RuntimeException e) {
                return false;
            }
        });
        String json = McpSupport.call(client, "generate_incident_report", Map.of(
                "incidentId", "PINC4821",
                "service", "checkout-api",
                "windowMinutes", 90,
                "channel", "inc-4821",
                "format", "json"));
        String markdown = McpSupport.call(client, "generate_incident_report", Map.of(
                "incidentId", "PINC4821",
                "service", "checkout-api",
                "windowMinutes", 90,
                "channel", "inc-4821",
                "format", "markdown"));
        String normalised = normalise(json);
        Files.createDirectories(E2ePaths.workDir());
        Files.writeString(E2ePaths.workDir().resolve("golden-incident-report.normalised.json"), normalised);
        PathSnapshot snapshot = PathSnapshot.of("golden-incident-report.json");
        if (!snapshot.exists()) {
            snapshot.write(normalised);
        }
        assertEquals(normalise(snapshot.read()), normalised);
        assertTrue(normalised.contains("POST /checkout 2400ms"), normalised);
        assertTrue(normalised.contains("e2e/kb/checkout-api-latency.md"), normalised);
        assertFalse(normalised.contains(E2ePaths.repoRoot().toAbsolutePath().toString()), normalised);
        assertFalse(normalised.contains("0.492"), normalised);
        assertTrue(normalised.contains("<score>"), normalised);
        assertTrue(normalised.contains("similarPastIncidents"), normalised);
        assertFalse(normalised.contains("alex@lumencart.test"), normalised);
        assertFalse(normalised.contains("415-555-0142"), normalised);
        assertTrue(normalised.contains("[redacted-email]"), normalised);
        assertTrue(normalised.contains("[redacted-phone]"), normalised);
        assertTrue(markdown.toLowerCase().contains("timeline") || markdown.contains("checkout-api"), markdown);
        Files.writeString(E2ePaths.workDir().resolve("sample-incident-report.md"), markdown);
        Files.writeString(E2ePaths.workDir().resolve("sample-incident-report.json"), json);
    }

    private static String normalise(String text) {
        return GoldenReportNormalizer.normalise(text, E2ePaths.repoRoot());
    }

    private record PathSnapshot(java.nio.file.Path path) {
        static PathSnapshot of(String name) throws Exception {
            java.nio.file.Path dir = E2ePaths.e2eDir().resolve("snapshots");
            Files.createDirectories(dir);
            return new PathSnapshot(dir.resolve(name));
        }

        boolean exists() {
            return Files.exists(path);
        }

        void write(String text) throws Exception {
            Files.writeString(path, text);
        }

        String read() throws Exception {
            return Files.readString(path);
        }
    }
}
