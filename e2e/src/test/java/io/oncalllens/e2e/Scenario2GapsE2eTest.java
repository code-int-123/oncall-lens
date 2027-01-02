package io.oncalllens.e2e;

import eu.rekawek.toxiproxy.model.ToxicDirection;
import io.modelcontextprotocol.client.McpSyncClient;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.ToxiproxyContainer;
import org.testcontainers.utility.DockerImageName;
import org.wiremock.integrations.testcontainers.WireMockContainer;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@Tag("scenario2")
class Scenario2GapsE2eTest {
    @TempDir
    Path temp;

    @Test
    void cancelledCallLeavesTheSessionUsable() throws Exception {
        try (WireMockContainer wiremock = new WireMockContainer(DockerImageName.parse("wiremock/wiremock:3.9.2"))) {
            wiremock.start();
            new WireMockAdmin(wiremock.getBaseUrl()).stub("""
                    {"request":{"method":"GET","urlPathPattern":"/incidents.*"},
                     "response":{"status":200,"headers":{"Content-Type":"application/json"},
                       "fixedDelayMilliseconds":8000,
                       "body":"{\\"incidents\\":[{\\"id\\":\\"SLOW\\",\\"title\\":\\"slow alert\\",\\"status\\":\\"triggered\\",\\"urgency\\":\\"high\\",\\"created_at\\":\\"2026-12-01T00:00:00Z\\",\\"service\\":{\\"summary\\":\\"checkout-api\\"},\\"assignments\\":[]}],\\"more\\":false}"}}
                    """);
            Path data = E2eSupport.work("s2-cancel");
            Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data,
                    "pagerduty:\n  apiToken: pd\n  apiBase: " + wiremock.getBaseUrl() + "\n"));
            Process process = startStdio(config);
            try {
                writeLine(process, "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-03-26\",\"capabilities\":{},\"clientInfo\":{\"name\":\"scenario2\",\"version\":\"0\"}}}");
                assertTrue(readUntil(process, "protocolVersion", 20).contains("protocolVersion"));
                writeLine(process, "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}");
                writeLine(process, "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/call\",\"params\":{\"name\":\"list_active_alerts\",\"arguments\":{\"sinceMinutes\":1000000,\"limit\":5}}}");
                Thread.sleep(400);
                writeLine(process, "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/cancelled\",\"params\":{\"requestId\":2,\"reason\":\"scenario2\"}}");
                writeLine(process, "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":{\"name\":\"list_connectors\",\"arguments\":{}}}");
                String reply = readUntil(process, "\"id\":3", 25);
                assertTrue(process.isAlive(), "server exited after cancellation");
                assertTrue(reply.contains("\"id\":3") || reply.contains("\"id\": 3") || reply.contains("connectors") || reply.contains("pagerduty"), reply);
            } finally {
                process.destroyForcibly();
            }
        }
    }

    @Test
    void onePartitionedConnectorDoesNotHideTheHealthyOne() throws Exception {
        try (Network network = Network.newNetwork();
             WireMockContainer healthy = new WireMockContainer(DockerImageName.parse("wiremock/wiremock:3.9.2"));
             WireMockContainer broken = new WireMockContainer(DockerImageName.parse("wiremock/wiremock:3.9.2")).withNetwork(network).withNetworkAliases("broken");
             ToxiproxyContainer toxiproxy = new ToxiproxyContainer(DockerImageName.parse("ghcr.io/shopify/toxiproxy:2.9.0")).withNetwork(network)) {
            healthy.start();
            broken.start();
            toxiproxy.start();
            new WireMockAdmin(healthy.getBaseUrl()).stubGet("/api/now/table/incident.*", 200, """
                    {"result":[{"sys_id":"ok1","number":"INC-OK","short_description":"healthy snow alert","priority":"1","state":"1","opened_at":"2026-12-01 00:00:00","cmdb_ci":"checkout-api"}]}
                    """);
            new WireMockAdmin(broken.getBaseUrl()).stubGet("/incidents.*", 200, """
                    {"incidents":[{"id":"PD-CUT","title":"partitioned pagerduty","status":"triggered","urgency":"high","created_at":"2026-12-01T00:00:00Z","service":{"summary":"checkout-api"},"assignments":[]}],"more":false}
                    """);
            var proxy = toxiproxy.getProxy(broken, 8080);
            proxy.toxics().timeout("cut", ToxicDirection.DOWNSTREAM, 1);
            Path data = E2eSupport.work("s2-partition");
            Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data, """
                    pagerduty:
                      apiToken: pd
                      apiBase: http://%s:%d
                    servicenow:
                      url: %s
                      user: snow
                      password: snow
                    """.formatted(toxiproxy.getHost(), proxy.getProxyPort(), healthy.getBaseUrl())));
            McpSyncClient client = McpSupport.stdio(config, false, Map.of("ONCALL_LENS_HTTP_TIMEOUT_SECONDS", "3"));
            try {
                String body = McpSupport.text(McpSupport.callRaw(client, "list_active_alerts",
                        Map.of("sinceMinutes", 1000000, "limit", 10)));
                assertTrue(body.contains("healthy snow alert") || body.contains("INC-OK"), body);
                assertFalse(body.contains("partitioned pagerduty"), body);
                assertTrue(body.toLowerCase().contains("pagerduty") || body.contains("connectorErrors") || body.toLowerCase().contains("timed"), body);
            } finally {
                McpSupport.close(client);
            }
        }
    }

    @Test
    void version030DataDirOpensUnder040() throws Exception {
        Path data = E2eSupport.work("s2-upgrade");
        Path audit = data.resolve("audit.sqlite");
        Files.deleteIfExists(audit);
        Files.deleteIfExists(data.resolve("approvals.sqlite"));
        sqlite(audit, """
                CREATE TABLE audit_log (
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  at TEXT NOT NULL,
                  subject TEXT NOT NULL,
                  username TEXT NOT NULL,
                  tool TEXT NOT NULL,
                  params TEXT NOT NULL,
                  status TEXT NOT NULL,
                  detail TEXT NOT NULL
                );
                INSERT INTO audit_log(at, subject, username, tool, params, status, detail)
                VALUES ('2026-06-01T00:00:00Z', 'legacy', 'legacy', 'list_connectors', '{}', 'ok', 'from-0.3.0');
                """);
        Path config = E2eSupport.write(data, "demo.yaml", E2eSupport.demoYaml(data, false));
        McpSyncClient client = McpSupport.stdio(config, false);
        try {
            assertTrue(McpSupport.call(client, "list_connectors", Map.of()).contains("demo"));
        } finally {
            McpSupport.close(client);
        }
        String rows = sqlite(audit, "SELECT detail FROM audit_log WHERE detail='from-0.3.0';");
        assertTrue(rows.contains("from-0.3.0"), rows);
        String count = sqlite(audit, "SELECT count(*) FROM audit_log;");
        assertTrue(Integer.parseInt(count.trim()) >= 2, count);
    }

    @Test
    void fullDataDirFailsClearly() throws Exception {
        assumeTrue(canUnshare(), "unprivileged mount namespace is unavailable");
        Path data = E2eSupport.work("s2-diskfull");
        Path mount = data.resolve("full");
        Files.createDirectories(mount);
        Path config = E2eSupport.write(data, "demo.yaml", E2eSupport.demoYaml(mount, false));
        Process process = new ProcessBuilder("unshare", "-Urnm", "bash", "-lc", """
                mount -t tmpfs -o size=96k tmpfs '%s'
                dd if=/dev/zero of='%s/fill' bs=1024 count=80 status=none || true
                java -jar '%s' --config '%s'
                """.formatted(mount, mount, E2ePaths.jar(), config))
                .redirectErrorStream(true)
                .start();
        boolean exited = process.waitFor(20, TimeUnit.SECONDS);
        if (!exited) {
            process.destroyForcibly();
        }
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertTrue(exited, output);
        assertTrue(process.exitValue() != 0, output);
        String lower = output.toLowerCase();
        assertTrue(lower.contains("space") || lower.contains("audit") || lower.contains("sqlite")
                || lower.contains("failed") || lower.contains("no space"), output);
    }

    @Test
    void pluginSeesOnlyItsOwnConfig() throws Exception {
        Path data = E2eSupport.work("s2-plugin-iso");
        Path plugins = data.resolve("plugins");
        Files.createDirectories(plugins);
        buildProbe(plugins.resolve("probe-a.jar"), "ProbeA", "probe-a", "alpha-marker-aaa", "beta-marker-bbb");
        buildProbe(plugins.resolve("probe-b.jar"), "ProbeB", "probe-b", "beta-marker-bbb", "alpha-marker-aaa");
        Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data, """
                plugins:
                  directory: %s
                  config:
                    ProbeA:
                      marker: alpha-marker-aaa
                    ProbeB:
                      marker: beta-marker-bbb
                """.formatted(plugins.toAbsolutePath())));
        McpSyncClient client = McpSupport.stdio(config, false);
        try {
            String alerts = McpSupport.call(client, "list_active_alerts", Map.of("limit", 10));
            assertTrue(alerts.contains("own-config-ok"), alerts);
            assertFalse(alerts.contains("missing-own-config"), alerts);
            assertFalse(alerts.contains("leaked-other-config"), alerts);
        } finally {
            McpSupport.close(client);
        }
    }

    @Test
    void approveAndExpireTogetherDoNotApplyTheWrite() throws Exception {
        Path data = E2eSupport.work("s2-expire-race");
        Path config = E2eSupport.write(data, "demo.yaml", """
                demo: true
                writesEnabled: true
                dataDir: %s
                kb:
                  paths: [%s]
                  embeddingProvider: hash
                  ingestOnStart: false
                security:
                  approvals:
                    required: true
                    allowSelfApprove: true
                    expiryMinutes: 15
                """.formatted(data.toAbsolutePath(), E2ePaths.repoRoot().resolve("demo/kb").toAbsolutePath()));
        int port = E2eSupport.freePort();
        Process server = McpSupport.startHttp(config, port, Map.of(), false);
        McpSyncClient client = McpSupport.http(port, null);
        try {
            String preview = McpSupport.text(McpSupport.callRaw(client, "acknowledge_alert",
                    Map.of("alertId", "PD-4821", "provider", "demo")));
            String id = preview.replaceAll("(?s).*\"pendingActionId\"\\s*:\\s*\"([^\"]+)\".*", "$1");
            assumeTrue(!id.equals(preview), preview);
            sqlite(data.resolve("approvals.sqlite"),
                    "UPDATE pending_actions SET expires_at='2000-01-01T00:00:00Z' WHERE id='" + id + "';");
            var pool = Executors.newFixedThreadPool(2);
            Future<String> first = pool.submit(() -> McpSupport.text(McpSupport.callRaw(client, "approve_action", Map.of("id", id))));
            Future<String> second = pool.submit(() -> McpSupport.text(McpSupport.callRaw(client, "approve_action", Map.of("id", id))));
            String a = first.get(30, TimeUnit.SECONDS);
            String b = second.get(30, TimeUnit.SECONDS);
            pool.shutdownNow();
            assertFalse(a.contains("\"ok\" : true") || a.contains("\"ok\": true"), a);
            assertFalse(b.contains("\"ok\" : true") || b.contains("\"ok\": true"), b);
            assertTrue((a + b).toLowerCase().contains("expired"), a + "\n" + b);
        } finally {
            McpSupport.close(client);
            McpSupport.stop(server);
        }
    }

    @Test
    void sqliteAuditTamperIsVisibleAndDocumented() throws Exception {
        Path data = E2eSupport.work("s2-tamper");
        Path config = E2eSupport.write(data, "demo.yaml", E2eSupport.demoYaml(data, false));
        McpSyncClient client = McpSupport.stdio(config, false);
        try {
            McpSupport.call(client, "list_connectors", Map.of());
        } finally {
            McpSupport.close(client);
        }
        Path audit = data.resolve("audit.sqlite");
        sqlite(audit, "UPDATE audit_log SET status='tampered' WHERE id=1;");
        String status = sqlite(audit, "SELECT status FROM audit_log WHERE id=1;");
        assertEquals("tampered", status.trim());
        String docs = Files.readString(E2ePaths.repoRoot().resolve("docs/security.md"));
        assertTrue(docs.contains("SQLite audit rows can be edited outside the process"), docs);
    }

    @Test
    void loopingPagerDutyPageStops() throws Exception {
        try (WireMockContainer wiremock = new WireMockContainer(DockerImageName.parse("wiremock/wiremock:3.9.2"))) {
            wiremock.start();
            new WireMockAdmin(wiremock.getBaseUrl()).stubGet("/incidents.*", 200, """
                    {"incidents":[{"id":"LOOP1","title":"looping page","status":"triggered","urgency":"high","created_at":"2026-12-01T00:00:00Z","service":{"summary":"checkout-api"},"assignments":[]}],"more":true}
                    """);
            Path data = E2eSupport.work("s2-loop");
            Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data,
                    "pagerduty:\n  apiToken: pd\n  apiBase: " + wiremock.getBaseUrl() + "\n"));
            McpSyncClient client = McpSupport.stdio(config, false);
            try {
                String body = McpSupport.call(client, "list_active_alerts", Map.of("sinceMinutes", 1000000, "limit", 10));
                assertTrue(body.contains("looping page") || body.contains("LOOP1"), body);
            } finally {
                McpSupport.close(client);
            }
        }
    }

    @Test
    void rateLimitResetHeaderIsHonoured() throws Exception {
        try (WireMockContainer wiremock = new WireMockContainer(DockerImageName.parse("wiremock/wiremock:3.9.2"))) {
            wiremock.start();
            WireMockAdmin admin = new WireMockAdmin(wiremock.getBaseUrl());
            admin.stub("""
                    {"scenarioName":"reset","requiredScenarioState":"Started","newScenarioState":"ready",
                     "request":{"method":"GET","urlPathPattern":"/incidents.*"},
                     "response":{"status":429,"headers":{"X-RateLimit-Reset":"1","Content-Type":"application/json"},"body":"{}"}}
                    """);
            admin.stub("""
                    {"scenarioName":"reset","requiredScenarioState":"ready",
                     "request":{"method":"GET","urlPathPattern":"/incidents.*"},
                     "response":{"status":200,"headers":{"Content-Type":"application/json"},
                       "body":"{\\"incidents\\":[{\\"id\\":\\"RL1\\",\\"title\\":\\"after-reset\\",\\"status\\":\\"triggered\\",\\"urgency\\":\\"high\\",\\"created_at\\":\\"2026-12-01T00:00:00Z\\",\\"service\\":{\\"summary\\":\\"checkout-api\\"},\\"assignments\\":[]}],\\"more\\":false}"}}
                    """);
            Path data = E2eSupport.work("s2-reset");
            Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data,
                    "pagerduty:\n  apiToken: pd\n  apiBase: " + wiremock.getBaseUrl() + "\n"));
            McpSyncClient client = McpSupport.stdio(config, false);
            try {
                String body = McpSupport.call(client, "list_active_alerts", Map.of("sinceMinutes", 1000000, "limit", 5));
                assertTrue(body.contains("after-reset") || body.contains("RL1"), body);
            } finally {
                McpSupport.close(client);
            }
        }
    }

    private void buildProbe(Path jar, String className, String connectorId, String ownSecret, String otherSecret) throws Exception {
        Path src = temp.resolve(className);
        Files.createDirectories(src);
        Files.writeString(src.resolve(className + ".java"), """
                import io.oncalllens.connector.api.*;
                import io.oncalllens.connector.api.model.Alert;
                import java.time.Instant;
                import java.util.List;
                import java.util.Map;
                import java.util.Set;
                public final class %s implements ConnectorProvider, Connector {
                    private ConnectorContext context;
                    public String apiVersion() { return ConnectorApi.VERSION; }
                    public java.util.List<Connector> create(ConnectorContext context) {
                        this.context = context;
                        return List.of(this);
                    }
                    public String id() { return "%s"; }
                    public String displayName() { return "%s"; }
                    public boolean enabled() { return true; }
                    public Set<Capability> capabilities() { return Set.of(Capability.ALERTS); }
                    public java.util.List<Alert> listAlerts(Queries.AlertQuery query) {
                        String own = context.optional("marker", "");
                        String seen = context.config().toString();
                        String title = "%s".equals(own) ? "own-config-ok" : "missing-own-config";
                        if (seen.contains("%s")) {
                            title = title + " leaked-other-config";
                        }
                        return List.of(new Alert(id(), id(), title, "checkout-api", "high", "triggered", Instant.parse("2026-12-01T00:00:00Z"), "", Map.of()));
                    }
                }
                """.formatted(className, connectorId, className, ownSecret, otherSecret));
        Path classes = temp.resolve(className + "-classes");
        Files.createDirectories(classes);
        Path api = E2ePaths.repoRoot().resolve("connector-api/target/oncall-lens-connector-api-0.6.0.jar");
        Process javac = new ProcessBuilder("javac", "-cp", api.toString(), "-d", classes.toString(), src.resolve(className + ".java").toString())
                .redirectErrorStream(true).start();
        String javacOut = new String(javac.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, javac.waitFor(), javacOut);
        Path service = classes.resolve("META-INF/services/io.oncalllens.connector.api.ConnectorProvider");
        Files.createDirectories(service.getParent());
        Files.writeString(service, className + "\n");
        Process pack = new ProcessBuilder("jar", "cf", jar.toString(), "-C", classes.toString(), ".")
                .redirectErrorStream(true).start();
        String packOut = new String(pack.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, pack.waitFor(), packOut);
    }

    private static boolean canUnshare() {
        try {
            Process process = new ProcessBuilder("unshare", "-Urnm", "true").start();
            return process.waitFor(5, TimeUnit.SECONDS) && process.exitValue() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private static String sqlite(Path db, String sql) throws Exception {
        Process process = new ProcessBuilder("sqlite3", db.toString(), sql).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), output);
        return output;
    }

    private static Process startStdio(Path config) throws Exception {
        return new ProcessBuilder("java", "-jar", E2ePaths.jar().toString(), "--config", config.toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start();
    }

    private static void writeLine(Process process, String line) throws Exception {
        OutputStream out = process.getOutputStream();
        out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private static String readUntil(Process process, String needle, int seconds) throws Exception {
        StringBuilder out = new StringBuilder();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        while (System.nanoTime() < deadline) {
            if (reader.ready()) {
                String line = reader.readLine();
                if (line == null) {
                    break;
                }
                out.append(line).append('\n');
                if (out.toString().contains(needle)) {
                    return out.toString();
                }
            } else {
                Thread.sleep(50);
            }
        }
        return out.toString();
    }
}
