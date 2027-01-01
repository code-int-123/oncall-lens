package io.oncalllens.e2e;

import io.modelcontextprotocol.client.McpSyncClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.testcontainers.utility.DockerImageName;
import org.wiremock.integrations.testcontainers.WireMockContainer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("plugins")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PluginE2eTest {
    private WireMockContainer wiremock;
    private WireMockAdmin admin;
    private Path sampleJar;

    @BeforeAll
    void start() throws Exception {
        wiremock = new WireMockContainer(DockerImageName.parse("wiremock/wiremock:3.9.2"));
        wiremock.start();
        admin = new WireMockAdmin(wiremock.getBaseUrl());
        sampleJar = buildSampleJar();
    }

    @AfterAll
    void stop() {
        if (wiremock != null) {
            wiremock.stop();
        }
    }

    @Test
    void javaPluginJarLoadsFromPluginsDir() throws Exception {
        Path data = E2eSupport.work("plugin-jar");
        Path plugins = data.resolve("plugins");
        Files.createDirectories(plugins);
        Files.copy(sampleJar, plugins.resolve("sample-connector.jar"), StandardCopyOption.REPLACE_EXISTING);
        Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data, """
                plugins:
                  directory: %s
                """.formatted(plugins.toAbsolutePath())));
        McpSyncClient client = McpSupport.stdio(config, false);
        try {
            String connectors = McpSupport.call(client, "list_connectors", Map.of());
            assertTrue(connectors.contains("sample"), connectors);
            String alerts = McpSupport.call(client, "list_active_alerts", Map.of("service", "checkout-api"));
            assertTrue(alerts.contains("SAMPLE-1") || alerts.contains("Sample checkout"), alerts);
        } finally {
            McpSupport.close(client);
        }
    }

    @Test
    void yamlConnectorReadsWireMock() throws Exception {
        admin.reset();
        admin.stubGet("/api/v2/incidents.json", 200, """
                {"incidents":[{"id":"SP1","name":"checkout degraded","status":"investigating","impact":"major","created_at":"2026-12-01T00:00:00Z","shortlink":"https://example.test/SP1","components":[{"name":"checkout-api"}]}]}
                """);
        Path data = E2eSupport.work("plugin-yaml");
        Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data, """
                httpConnectors:
                  - id: statuspage
                    displayName: Status
                    baseUrl: %s
                    auth:
                      type: none
                    endpoints:
                      alerts:
                        path: /api/v2/incidents.json
                        items: $.incidents
                        fields:
                          id: $.id
                          title: $.name
                          service: $.components[0].name
                          severity: $.impact
                          status: $.status
                          startedAt: $.created_at
                          url: $.shortlink
                """.formatted(wiremock.getBaseUrl())));
        McpSyncClient client = McpSupport.stdio(config, false);
        try {
            String alerts = McpSupport.call(client, "list_active_alerts", Map.of("service", "checkout-api"));
            assertTrue(alerts.contains("SP1") || alerts.contains("checkout degraded"), alerts);
        } finally {
            McpSupport.close(client);
        }
    }

    @Test
    void mcpProxyConnectorReadsRemoteDemoServer() throws Exception {
        Path remoteData = E2eSupport.work("plugin-proxy-remote");
        int remotePort = E2eSupport.freePort();
        Path remoteConfig = E2eSupport.write(remoteData, "remote.yaml", E2eSupport.demoYaml(remoteData, false) + """
                transport: http
                http:
                  host: 127.0.0.1
                  port: %d
                """.formatted(remotePort));
        Process remote = McpSupport.startHttp(remoteConfig, remotePort, Map.of(), true);
        try {
            Path data = E2eSupport.work("plugin-proxy");
            Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data, """
                    mcpProxies:
                      - id: remote-demo
                        url: http://127.0.0.1:%d/mcp
                    """.formatted(remotePort)));
            McpSyncClient client = McpSupport.stdio(config, false);
            try {
                String connectors = McpSupport.call(client, "list_connectors", Map.of());
                assertTrue(connectors.contains("remote-demo"), connectors);
                String alerts = McpSupport.call(client, "list_active_alerts", Map.of("service", "checkout-api"));
                assertTrue(alerts.contains("PD-4821") || alerts.contains("checkout-api"), alerts);
            } finally {
                McpSupport.close(client);
            }
        } finally {
            McpSupport.stop(remote);
        }
    }

    @Test
    void checksumPinRejectsTamperedJar() throws Exception {
        Path data = E2eSupport.work("plugin-pin");
        Path plugins = data.resolve("plugins");
        Files.createDirectories(plugins);
        Path jar = plugins.resolve("sample-connector.jar");
        Files.copy(sampleJar, jar, StandardCopyOption.REPLACE_EXISTING);
        String pin = sha256(jar);
        Files.write(jar, new byte[] {0x00}, java.nio.file.StandardOpenOption.APPEND);
        Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data, """
                plugins:
                  directory: %s
                  requirePins: true
                  pins:
                    sample-connector.jar: %s
                """.formatted(plugins.toAbsolutePath(), pin)));
        E2eSupport.Startup startup = E2eSupport.run(config, "--ingest-only");
        assertNotEquals(0, startup.exitCode(), startup.output());
        assertTrue(startup.output().toLowerCase().contains("checksum"), startup.output());
    }

    @Test
    void pluginWriteGoesThroughApproval() throws Exception {
        Path data = E2eSupport.work("plugin-write");
        Path plugins = data.resolve("plugins");
        Files.createDirectories(plugins);
        Files.copy(sampleJar, plugins.resolve("sample-connector.jar"), StandardCopyOption.REPLACE_EXISTING);
        int port = E2eSupport.freePort();
        Path config = E2eSupport.write(data, "cfg.yaml", """
                demo: false
                writesEnabled: true
                transport: http
                http:
                  host: 127.0.0.1
                  port: %d
                dataDir: %s
                kb:
                  embeddingProvider: hash
                  ingestOnStart: false
                plugins:
                  directory: %s
                security:
                  approvals:
                    required: true
                    allowSelfApprove: true
                    expiryMinutes: 15
                  audit:
                    enabled: true
                    storage: sqlite
                    sqlitePath: %s
                """.formatted(port, data.toAbsolutePath(), plugins.toAbsolutePath(),
                data.resolve("audit.sqlite").toAbsolutePath()));
        Process server = McpSupport.startHttp(config, port, Map.of(), false);
        McpSyncClient client = McpSupport.http(port, null);
        try {
            String preview = McpSupport.call(client, "acknowledge_alert", Map.of("provider", "sample", "alertId", "SAMPLE-1"));
            assertTrue(preview.contains("pending"), preview);
            String id = extract(preview, "pendingActionId");
            String approved = McpSupport.call(client, "approve_action", Map.of("id", id));
            assertTrue(approved.contains("approved") || approved.contains("ok"), approved);
        } finally {
            McpSupport.close(client);
            McpSupport.stop(server);
        }
    }

    private static Path buildSampleJar() throws Exception {
        Path jar = E2ePaths.repoRoot().resolve("examples/sample-connector/target/sample-connector.jar");
        if (!Files.isRegularFile(jar)) {
            Process process = new ProcessBuilder("mvn", "-B", "-f",
                    E2ePaths.repoRoot().resolve("examples/sample-connector/pom.xml").toString(),
                    "-DskipTests", "package")
                    .inheritIO()
                    .start();
            if (process.waitFor() != 0) {
                throw new IllegalStateException("Failed to build sample connector");
            }
        }
        return jar;
    }

    private static String sha256(Path jar) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(jar));
        return HexFormat.of().formatHex(digest);
    }

    private static String extract(String json, String key) {
        String needle = "\"" + key + "\"";
        int idx = json.indexOf(needle);
        int colon = json.indexOf(':', idx);
        int first = json.indexOf('"', colon + 1);
        int second = json.indexOf('"', first + 1);
        return json.substring(first + 1, second);
    }
}
