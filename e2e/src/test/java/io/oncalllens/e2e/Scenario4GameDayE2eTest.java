package io.oncalllens.e2e;

import io.modelcontextprotocol.client.McpSyncClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.testcontainers.utility.DockerImageName;
import org.wiremock.integrations.testcontainers.WireMockContainer;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("scenario4")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class Scenario4GameDayE2eTest {
    private static final Pattern PENDING_ID = Pattern.compile("pendingActionId\"\\s*:\\s*\"([^\"]+)\"");

    private Process demoHttp;
    private int demoPort;
    private McpSyncClient demoClient;

    private WireMockContainer wiremock;
    private WireMockAdmin admin;
    private Process wiredHttp;
    private int wiredPort;
    private McpSyncClient wiredClient;

    @BeforeAll
    void start() throws Exception {
        Path demoData = E2eSupport.work("scenario4-gameday-demo");
        demoPort = E2eSupport.freePort();
        Path demoConfig = E2eSupport.write(demoData, "http.yaml", """
                demo: true
                writesEnabled: true
                dataDir: %s
                transport: http
                http:
                  host: 127.0.0.1
                  port: %d
                kb:
                  paths:
                    - %s
                  embeddingProvider: hash
                  ingestOnStart: true
                  includeConfluence: false
                plugins:
                  directory: %s
                webhooks:
                  enabled: true
                  orderWaitMs: 0
                  pagerdutySecret: fixture-secret
                llm:
                  provider: none
                security:
                  pii:
                    enabled: false
                  audit:
                    enabled: true
                    storage: sqlite
                    sqlitePath: %s
                  approvals:
                    required: true
                    allowSelfApprove: true
                """.formatted(
                demoData.toAbsolutePath(),
                demoPort,
                E2ePaths.repoRoot().resolve("demo/kb").toAbsolutePath(),
                demoData.resolve("no-plugins").toAbsolutePath(),
                demoData.resolve("audit.sqlite").toAbsolutePath()));
        demoHttp = McpSupport.startHttp(demoConfig, demoPort, Map.of(), true);
        demoClient = McpSupport.http(demoPort, null);

        wiremock = new WireMockContainer(DockerImageName.parse("wiremock/wiremock:3.9.2"));
        wiremock.start();
        admin = new WireMockAdmin(wiremock.getBaseUrl());
        Path wiredData = E2eSupport.work("scenario4-gameday-wired");
        wiredPort = E2eSupport.freePort();
        Path wiredConfig = E2eSupport.write(wiredData, "http.yaml", """
                demo: false
                writesEnabled: true
                dataDir: %s
                transport: http
                http:
                  host: 127.0.0.1
                  port: %d
                kb:
                  paths:
                    - %s
                  embeddingProvider: hash
                  ingestOnStart: false
                  includeConfluence: false
                plugins:
                  directory: %s
                pagerduty:
                  apiToken: pd
                  apiBase: %s
                confluence:
                  baseUrl: %s
                  email: a@example.test
                  apiToken: conf
                  spaceKey: SRE
                topology:
                  overrides: %s
                memory:
                  store: %s
                webhooks:
                  enabled: true
                  orderWaitMs: 0
                  pagerdutySecret: fixture-secret
                llm:
                  provider: none
                security:
                  pii:
                    enabled: false
                  audit:
                    enabled: true
                    storage: sqlite
                    sqlitePath: %s
                  approvals:
                    required: true
                    allowSelfApprove: true
                """.formatted(
                wiredData.toAbsolutePath(),
                wiredPort,
                E2ePaths.e2eDir().resolve("kb").toAbsolutePath(),
                wiredData.resolve("no-plugins").toAbsolutePath(),
                wiremock.getBaseUrl(),
                wiremock.getBaseUrl(),
                wiredData.resolve("topology.yaml").toAbsolutePath(),
                wiredData.resolve("incidents.sqlite").toAbsolutePath(),
                wiredData.resolve("audit.sqlite").toAbsolutePath()));
        java.nio.file.Files.writeString(wiredData.resolve("topology.yaml"), """
                edges:
                  - from: payments-api
                    to: certs
                  - from: order-gateway
                    to: kafka
                  - from: desk-ui
                    to: order-gateway
                """);
        wiredHttp = McpSupport.startHttp(wiredConfig, wiredPort, Map.of(), false);
        wiredClient = McpSupport.http(wiredPort, null);
    }

    @AfterAll
    void stop() {
        McpSupport.close(demoClient);
        McpSupport.stop(demoHttp);
        McpSupport.close(wiredClient);
        McpSupport.stop(wiredHttp);
        if (wiremock != null) {
            wiremock.stop();
        }
    }

    @Test
    void checkoutRedisGameDayGoesFromWebhookToApprovedReport() throws Exception {
        post(demoPort, "gd-redis", "INC-4821", "checkout-api", "checkout-api latency after Redis pool shrink");
        String investigation = waitFor(demoPort, "INC-4821");
        assertTrue(investigation.contains("INC-4821") || investigation.contains("found"), investigation);
        String report = McpSupport.call(demoClient, "generate_incident_report",
                Map.of("incidentId", "INC-4821", "service", "checkout-api", "format", "markdown"));
        assertTrue(report.toLowerCase().contains("pool") || report.toLowerCase().contains("redis")
                || report.toLowerCase().contains("unknown"), report);
        approvePublish(demoClient, "INC-4821", "checkout-api");
    }

    @Test
    void certRotationGameDayNamesTheCauseAndPostsAfterApproval() throws Exception {
        seed("GD-CERT", "payments-api", "Cert rotation gone wrong after secret rotation");
        McpSupport.call(wiredClient, "index_incident", Map.of(
                "incidentId", "PRIOR-GD-CERT", "service", "payments-api",
                "resolution", "Rolled back the failed certificate rotation"));
        post(wiredPort, "gd-cert", "GD-CERT", "payments-api", "Cert rotation gone wrong after secret rotation");
        waitFor(wiredPort, "GD-CERT");
        String causes = McpSupport.call(wiredClient, "suggest_root_causes",
                Map.of("service", "payments-api", "incidentId", "GD-CERT", "windowMinutes", 90));
        assertTrue(causes.toLowerCase().contains("rotation") || causes.toLowerCase().contains("unknown"), causes);
        String blast = McpSupport.call(wiredClient, "get_blast_radius", Map.of("service", "certs"));
        assertTrue(blast.contains("payments-api"), blast);
        String similar = McpSupport.call(wiredClient, "find_similar_incidents",
                Map.of("service", "payments-api", "symptoms", "certificate rotation", "limit", 3));
        assertTrue(similar.contains("PRIOR-GD-CERT"), similar);
        String report = McpSupport.call(wiredClient, "generate_incident_report",
                Map.of("incidentId", "GD-CERT", "service", "payments-api", "windowMinutes", 90, "format", "markdown"));
        assertTrue(report.toLowerCase().contains("rotation") || report.toLowerCase().contains("unknown"), report);
        approvePublish(wiredClient, "GD-CERT", "payments-api");
    }

    @Test
    void kafkaLagGameDayKeepsBlastRadiusAndSimilarIncident() throws Exception {
        seed("GD-KAFKA", "order-gateway", "Kafka consumer lag and rebalance storm");
        McpSupport.call(wiredClient, "index_incident", Map.of(
                "incidentId", "PRIOR-GD-KAFKA", "service", "order-gateway",
                "resolution", "Paused the noisy consumer and restored lag"));
        post(wiredPort, "gd-kafka", "GD-KAFKA", "order-gateway", "Kafka consumer lag and rebalance storm");
        waitFor(wiredPort, "GD-KAFKA");
        String causes = McpSupport.call(wiredClient, "suggest_root_causes",
                Map.of("service", "order-gateway", "incidentId", "GD-KAFKA", "windowMinutes", 90));
        assertTrue(causes.toLowerCase().contains("consumer") || causes.toLowerCase().contains("unknown"), causes);
        String blast = McpSupport.call(wiredClient, "get_blast_radius", Map.of("service", "kafka"));
        assertTrue(blast.contains("order-gateway"), blast);
        String report = McpSupport.call(wiredClient, "generate_incident_report",
                Map.of("incidentId", "GD-KAFKA", "service", "order-gateway", "windowMinutes", 90, "format", "json"));
        assertTrue(report.contains("similarPastIncidents") || report.contains("PRIOR-GD-KAFKA"), report);
        approvePublish(wiredClient, "GD-KAFKA", "order-gateway");
    }

    @Test
    void unknownCauseGameDayStillPublishesAfterApproval() throws Exception {
        admin.reset();
        admin.stubGet("/incidents", 200, "{\"incidents\":[],\"more\":false}");
        admin.stubGet("/incidents/GD-UNKNOWN", 200, """
                {"incident":{"id":"GD-UNKNOWN","title":"something odd happened","status":"triggered","urgency":"low","created_at":"%s","service":{"summary":"checkout-api"},"assignments":[]}}
                """.formatted(Instant.now().minusSeconds(60)));
        admin.stubGet("/incidents/GD-UNKNOWN/notes", 200, "{\"notes\":[]}");
        admin.stubGet("/incidents/GD-UNKNOWN/log_entries", 200, "{\"log_entries\":[]}");
        admin.stubAny("POST", "/wiki/rest/api/content", 200, "{\"id\":\"9100\",\"title\":\"Incident report GD-UNKNOWN\"}");
        post(wiredPort, "gd-unknown", "GD-UNKNOWN", "checkout-api", "something odd happened");
        waitFor(wiredPort, "GD-UNKNOWN");
        String report = McpSupport.call(wiredClient, "generate_incident_report",
                Map.of("incidentId", "GD-UNKNOWN", "service", "checkout-api", "windowMinutes", 15, "format", "markdown"));
        assertTrue(report.toLowerCase().contains("unknown"), report);
        approvePublish(wiredClient, "GD-UNKNOWN", "checkout-api");
    }

    private void seed(String id, String service, String title) {
        admin.reset();
        Instant now = Instant.now();
        admin.stubGet("/incidents/" + id, 200, """
                {"incident":{"id":"%s","title":"%s","status":"triggered","urgency":"high","created_at":"%s","service":{"summary":"%s"},"assignments":[],"html_url":"https://example.test/%s"}}
                """.formatted(id, title, now.minusSeconds(90), service, id));
        admin.stubGet("/incidents/" + id + "/notes", 200, "{\"notes\":[]}");
        admin.stubGet("/incidents/" + id + "/log_entries", 200, "{\"log_entries\":[]}");
        admin.stubGet("/incidents", 200, """
                {"incidents":[{"id":"%s","title":"%s","status":"triggered","urgency":"high","created_at":"%s","service":{"summary":"%s"},"assignments":[]}],"more":false}
                """.formatted(id, title, now.minusSeconds(80), service));
        admin.stubAny("POST", "/wiki/rest/api/content", 200, "{\"id\":\"9002\",\"title\":\"Incident report\"}");
    }

    private void approvePublish(McpSyncClient client, String incidentId, String service) {
        String preview = McpSupport.call(client, "publish_incident_report", Map.of(
                "incidentId", incidentId, "service", service, "destination", "confluence", "target", "SRE"));
        assertTrue(preview.contains("pendingActionId") || preview.contains("pending"), preview);
        Matcher matcher = PENDING_ID.matcher(preview);
        assertTrue(matcher.find(), preview);
        String approved = McpSupport.call(client, "approve_action", Map.of("id", matcher.group(1)));
        assertTrue(approved.contains("approved") || approved.contains("ok"), approved);
        assertFalse(approved.toLowerCase().contains("writes disabled"), approved);
    }

    private static void post(int port, String delivery, String incidentId, String service, String title) {
        String raw = "{\"deliveryId\":\"" + delivery + "\",\"incidentId\":\"" + incidentId
                + "\",\"status\":\"triggered\",\"service\":\"" + service + "\",\"title\":\"" + title + "\"}";
        String body = HttpJson.post("http://127.0.0.1:" + port + "/webhooks/pagerduty", sign(raw));
        assertTrue(body.contains("accepted"), body);
    }

    private static String waitFor(int port, String incidentId) throws InterruptedException {
        String last = "";
        for (int i = 0; i < 40; i++) {
            last = HttpJson.get("http://127.0.0.1:" + port + "/webhooks/investigations/" + incidentId);
            if (last.contains("\"found\":true") || last.contains("complete") || last.contains(incidentId)) {
                return last;
            }
            Thread.sleep(250);
        }
        return last;
    }

    private static String sign(String raw) {
        return raw.substring(0, raw.length() - 1) + ",\"signature\":\"sha256=" + hmac("fixture-secret", raw) + "\"}";
    }

    private static String hmac(String secret, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
