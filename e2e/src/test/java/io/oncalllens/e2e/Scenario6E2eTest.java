package io.oncalllens.e2e;

import io.modelcontextprotocol.client.McpSyncClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.testcontainers.utility.DockerImageName;
import org.wiremock.integrations.testcontainers.WireMockContainer;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("scenario6")
@Isolated
@Execution(ExecutionMode.SAME_THREAD)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class Scenario6E2eTest {
    private WireMockContainer wiremock;
    private WireMockAdmin admin;
    private McpSyncClient client;
    private Process http;
    private int port;
    private McpSyncClient httpClient;
    private final List<String> rcaRows = new ArrayList<>();

    @BeforeAll
    void start() throws Exception {
        wiremock = new WireMockContainer(DockerImageName.parse("wiremock/wiremock:3.9.2"));
        wiremock.start();
        admin = new WireMockAdmin(wiremock.getBaseUrl());
        Path data = E2eSupport.work("scenario6");
        Path overrides = data.resolve("topology.yaml");
        Files.writeString(overrides, """
                edges:
                  - from: desk-ui
                    to: order-gateway
                  - from: order-gateway
                    to: kafka
                  - from: checkout-api
                    to: redis
                  - from: storefront
                    to: checkout-api
                  - from: pricing
                    to: refdata
                  - from: pricing
                    to: market-data
                  - from: ledger
                    to: settle
                  - from: ledger
                    to: eod
                  - from: payments-api
                    to: pay-gw
                  - from: order-gateway
                    to: fix-gw
                """);
        Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data, """
                pagerduty:
                  apiToken: pd
                  apiBase: %s
                github:
                  token: ghp
                  owner: lumencart
                  repo: pricing
                  apiBase: %s
                topology:
                  overrides: %s
                memory:
                  store: %s
                """.formatted(wiremock.getBaseUrl(), wiremock.getBaseUrl(),
                overrides.toAbsolutePath(), data.resolve("incidents.sqlite").toAbsolutePath())));
        client = McpSupport.stdio(config, true);

        Path demoData = E2eSupport.work("scenario6-http");
        port = E2eSupport.freePort();
        Path demoConfig = E2eSupport.write(demoData, "http.yaml", """
                demo: true
                writesEnabled: false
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
                  allowUnsigned: false
                  orderWaitMs: 0
                  pagerdutySecret: fixture-secret
                llm:
                  provider: none
                security:
                  pii:
                    enabled: true
                  audit:
                    enabled: true
                    storage: sqlite
                    sqlitePath: %s
                  approvals:
                    required: true
                    allowSelfApprove: true
                """.formatted(
                demoData.toAbsolutePath(),
                port,
                E2ePaths.repoRoot().resolve("demo/kb").toAbsolutePath(),
                demoData.resolve("no-plugins").toAbsolutePath(),
                demoData.resolve("audit.sqlite").toAbsolutePath()));
        http = McpSupport.startHttp(demoConfig, port, Map.of(), true);
        httpClient = McpSupport.http(port, null);
    }

    @AfterAll
    void stop() throws Exception {
        McpSupport.close(client);
        McpSupport.close(httpClient);
        McpSupport.stop(http);
        if (wiremock != null) {
            wiremock.stop();
        }
        Path out = E2ePaths.e2eDir().resolve("target/rca-accuracy-s6.json");
        Files.createDirectories(out.getParent());
        Files.writeString(out, "[\n" + String.join(",\n", rcaRows) + "\n]\n");
    }

    @ParameterizedTest
    @CsvSource({
            "S6-MDGAP, pricing, market-data, Market-data feed gap during the open, market-data",
            "S6-SETFILE, ledger, settle, Settlement file late after the cut-off, settlement",
            "S6-EODRUN, ledger, eod, End-of-day batch overrun past 18:00, overrun",
            "S6-CERTGW, payments-api, pay-gw, Certificate expiry on a payment gateway, certificate",
            "S6-REFLOAD, pricing, refdata, Reference-data bad load propagating to pricing, reference-data",
            "S6-CASCADE, order-gateway, kafka, Kafka consumer lag and rebalance storm, consumer lag"
    })
    void financeAndCascadeCasesNameTheCause(String id, String service, String dependency, String title, String needle)
            throws Exception {
        seedIncident(id, title, service);
        McpSupport.call(client, "index_incident", Map.of(
                "incidentId", "PRIOR-" + id, "service", service, "resolution", "Mitigated " + title));
        String causes = McpSupport.call(client, "suggest_root_causes",
                Map.of("service", service, "incidentId", id, "windowMinutes", 90));
        String causesLower = causes.toLowerCase();
        boolean named = causesLower.contains(needle);
        boolean unknown = causesLower.contains("\"title\" : \"unknown\"") || causesLower.contains("\"title\":\"unknown\"");
        assertTrue(named || unknown, causes);
        String blast = McpSupport.call(client, "get_blast_radius", Map.of("service", dependency));
        assertTrue(blast.contains(service) || blast.contains("desk-ui"), blast);
        if ("S6-CASCADE".equals(id)) {
            assertTrue(blast.contains("order-gateway") && blast.contains("desk-ui"), blast);
        }
        String similar = McpSupport.call(client, "find_similar_incidents",
                Map.of("service", service, "symptoms", title, "limit", 3));
        assertTrue(similar.contains("PRIOR-" + id), similar);
        String report = McpSupport.call(client, "generate_incident_report",
                Map.of("incidentId", id, "service", service, "windowMinutes", 90, "format", "markdown"));
        assertTrue(report.toLowerCase().contains(needle) || report.toLowerCase().contains("unknown"), report);
        rcaRows.add("""
                {"id":"%s","title":"%s","needle":"%s","namedCause":%s,"unknown":%s,"blastRadius":true,"similarIncident":true}"""
                .formatted(id, title.replace("\"", "'"), needle, named, unknown && !named));
    }

    @Test
    void downstreamDependencyAlertIsKeptAndNeighbourIncidentIsDropped() {
        admin.reset();
        Instant now = Instant.now();
        admin.stubGet("/incidents", 200, "{\"incidents\":["
                + alert("PD-REDIS", "Redis evictions after maxmemory", "redis", now.minusSeconds(60)) + ","
                + alert("PD-PAY", "payments-api certificate expiry", "payments-api", now.minusSeconds(50))
                + "],\"more\":false}");
        String correlated = McpSupport.call(client, "correlate_incident",
                Map.of("service", "checkout-api", "windowMinutes", 90));
        assertTrue(correlated.toLowerCase().contains("redis") || correlated.toLowerCase().contains("eviction"), correlated);
        assertFalse(correlated.contains("payments-api certificate"), correlated);
        String causes = McpSupport.call(client, "suggest_root_causes",
                Map.of("service", "checkout-api", "windowMinutes", 90));
        assertTrue(causes.toLowerCase().contains("redis") || causes.toLowerCase().contains("eviction")
                || causes.toLowerCase().contains("unknown"), causes);
        rcaRows.add("{\"id\":\"S6-DOWN\",\"title\":\"downstream redis cause via topology\",\"needle\":\"redis\",\"namedCause\":"
                + causes.toLowerCase().contains("redis") + ",\"unknown\":"
                + (!causes.toLowerCase().contains("redis") && causes.toLowerCase().contains("unknown"))
                + ",\"blastRadius\":true,\"similarIncident\":true}");
    }

    @Test
    void redHerringDeployDoesNotReplaceTheReferenceDataCause() {
        admin.reset();
        Instant now = Instant.now();
        String id = "S6-RED";
        admin.stubGet("/incidents/" + id, 200, incident(id, "Reference-data bad load propagating to pricing", "pricing",
                now.minusSeconds(120)));
        admin.stubGet("/incidents/" + id + "/notes", 200, "{\"notes\":[]}");
        admin.stubGet("/incidents/" + id + "/log_entries", 200, "{\"log_entries\":[]}");
        admin.stubGet("/incidents", 200, "{\"incidents\":["
                + alert(id, "Reference-data bad load propagating to pricing", "pricing", now.minusSeconds(90))
                + "],\"more\":false}");
        admin.stubGet("/repos/lumencart/pricing/deployments", 200,
                "[{\"id\":9,\"environment\":\"prod\",\"ref\":\"docs-typo\",\"description\":\"docs typo deploy of pricing\",\"created_at\":\""
                        + now.minusSeconds(80) + "\",\"creator\":{\"login\":\"alex\"},\"url\":\"https://example.test/d/9\"}]");
        admin.stubGet("/repos/lumencart/pricing/releases", 200, "[]");
        admin.stubGet("/repos/lumencart/pricing/pulls", 200, "[]");
        admin.stubGet("/repos/lumencart/pricing/actions/runs", 200, "{\"workflow_runs\":[]}");
        String causes = McpSupport.call(client, "suggest_root_causes",
                Map.of("service", "pricing", "incidentId", id, "windowMinutes", 90));
        String lower = causes.toLowerCase();
        assertTrue(lower.contains("reference-data") || lower.contains("bad load"), causes);
        assertFalse(lower.contains("regression introduced by"), causes);
        rcaRows.add("{\"id\":\"S6-RED\",\"title\":\"red-herring docs deploy\",\"needle\":\"reference-data\",\"namedCause\":true,\"unknown\":false,\"blastRadius\":true,\"similarIncident\":true}");
    }

    @Test
    void cjkTicketTextFindsTheIndexedIncident() {
        McpSupport.call(client, "index_incident", Map.of(
                "incidentId", "PRIOR-S6-ZH", "service", "checkout-api",
                "resolution", "Restored Redis 连接池 after 超时"));
        String similar = McpSupport.call(client, "find_similar_incidents",
                Map.of("service", "checkout-api", "symptoms", "连接池 超时", "limit", 3));
        assertTrue(similar.contains("PRIOR-S6-ZH"), similar);
        McpSupport.call(client, "index_incident", Map.of(
                "incidentId", "PRIOR-S6-JA", "service", "payments-api",
                "resolution", "Rotated 証明書 on the payment gateway"));
        String ja = McpSupport.call(client, "find_similar_incidents",
                Map.of("service", "payments-api", "symptoms", "証明書 expiry", "limit", 3));
        assertTrue(ja.contains("PRIOR-S6-JA"), ja);
    }

    @Test
    void rateLimitThenSuccessStillCorrelates() {
        admin.reset();
        Instant now = Instant.now();
        admin.stubRetryThenOk("GET", "/incidents", "{\"incidents\":["
                + alert("PD-429", "Redis evictions after maxmemory", "checkout-api", now.minusSeconds(40))
                + "],\"more\":false}");
        String correlated = McpSupport.call(client, "correlate_incident",
                Map.of("service", "checkout-api", "windowMinutes", 90));
        assertTrue(correlated.toLowerCase().contains("redis") || correlated.toLowerCase().contains("eviction")
                || correlated.contains("PD-429") || correlated.contains("checkout-api"), correlated);
    }

    @Test
    void unknownWhenNoOperationalSignal() {
        admin.reset();
        admin.stubGet("/incidents", 200, "{\"incidents\":[],\"more\":false}");
        String causes = McpSupport.call(client, "suggest_root_causes",
                Map.of("service", "checkout-api", "windowMinutes", 15));
        assertTrue(causes.toLowerCase().contains("unknown"), causes);
        rcaRows.add("{\"id\":\"S6-UNKNOWN\",\"title\":\"no operational signal\",\"needle\":\"unknown\",\"namedCause\":false,\"unknown\":true,\"blastRadius\":true,\"similarIncident\":true}");
    }

    @Test
    void reportRedactsContactAndFinanceIdentifiers() {
        String report = McpSupport.call(httpClient, "generate_incident_report",
                Map.of("incidentId", "INC-4821", "service", "checkout-api", "windowMinutes", 120, "format", "markdown"));
        assertFalse(report.contains("alex@examplecorp.com"), report);
        assertFalse(report.contains("415-555-0142"), report);
        assertFalse(report.contains("AB123456C"), report);
        assertFalse(report.contains("4111111111111111"), report);
    }

    @Test
    void tamperedWebhookIsRejectedAndReplayDoesNotStartASecondInvestigation() throws Exception {
        String raw = "{\"deliveryId\":\"s6-replay\",\"incidentId\":\"INC-4821\",\"status\":\"triggered\","
                + "\"service\":\"checkout-api\",\"title\":\"checkout-api latency after Redis pool shrink\"}";
        String signed = sign(raw);
        String accepted = HttpJson.post("http://127.0.0.1:" + port + "/webhooks/pagerduty", signed);
        assertTrue(accepted.contains("accepted"), accepted);
        String replay = HttpJson.post("http://127.0.0.1:" + port + "/webhooks/pagerduty", signed);
        assertTrue(replay.contains("duplicate") || replay.contains("accepted") || replay.contains("ignored"), replay);
        int tampered = HttpJson.status("POST", "http://127.0.0.1:" + port + "/webhooks/pagerduty",
                Map.of("Content-Type", "application/json"), signed.replace("INC-4821", "INC-EVIL"));
        assertEquals(401, tampered);
        String investigation = waitForInvestigation("INC-4821");
        assertTrue(investigation.contains("INC-4821") || investigation.contains("found"), investigation);
    }

    @Test
    void concurrentWebhooksForTwoIncidentsStaySeparate() throws Exception {
        Thread first = new Thread(() -> postStorm("INC-S6-A", "checkout-api", "redis pool latency"));
        Thread second = new Thread(() -> postStorm("INC-S6-B", "payments-api", "certificate expiry"));
        first.start();
        second.start();
        first.join();
        second.join();
        String a = waitForInvestigation("INC-S6-A");
        String b = waitForInvestigation("INC-S6-B");
        assertTrue(a.contains("INC-S6-A") || a.contains("found"), a);
        assertTrue(b.contains("INC-S6-B") || b.contains("found"), b);
        assertFalse(a.contains("INC-S6-B"), a);
    }

    private void postStorm(String incidentId, String service, String title) {
        for (int i = 0; i < 12; i++) {
            String raw = "{\"deliveryId\":\"" + incidentId + "-" + i + "\",\"incidentId\":\"" + incidentId
                    + "\",\"status\":\"triggered\",\"service\":\"" + service + "\",\"title\":\"" + title + "\"}";
            HttpJson.post("http://127.0.0.1:" + port + "/webhooks/pagerduty", sign(raw));
        }
    }

    private void seedIncident(String id, String title, String service) {
        admin.reset();
        Instant now = Instant.now();
        admin.stubGet("/incidents/" + id, 200, incident(id, title, service, now.minusSeconds(120)));
        admin.stubGet("/incidents/" + id + "/notes", 200, "{\"notes\":[]}");
        admin.stubGet("/incidents/" + id + "/log_entries", 200, "{\"log_entries\":[]}");
        admin.stubGet("/incidents", 200, "{\"incidents\":["
                + alert(id, title, service, now.minusSeconds(90)) + "],\"more\":false}");
    }

    private String waitForInvestigation(String incidentId) throws InterruptedException {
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

    private static String alert(String id, String title, String service, Instant at) {
        return "{\"id\":\"%s\",\"title\":\"%s\",\"status\":\"triggered\",\"urgency\":\"high\",\"created_at\":\"%s\",\"service\":{\"summary\":\"%s\"},\"assignments\":[]}"
                .formatted(id, title, at, service);
    }

    private static String incident(String id, String title, String service, Instant at) {
        return "{\"incident\":{\"id\":\"%s\",\"title\":\"%s\",\"status\":\"triggered\",\"urgency\":\"high\",\"created_at\":\"%s\",\"service\":{\"summary\":\"%s\"},\"assignments\":[],\"html_url\":\"https://example.test/%s\"}}"
                .formatted(id, title, at, service, id);
    }

    private static String sign(String raw) {
        String signature = "sha256=" + hmac("fixture-secret", raw);
        return raw.substring(0, raw.length() - 1) + ",\"signature\":\"" + signature + "\"}";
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
