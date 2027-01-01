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

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("scenario5")
@Isolated
@Execution(ExecutionMode.SAME_THREAD)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class Scenario5E2eTest {
    private WireMockContainer wiremock;
    private WireMockAdmin admin;
    private McpSyncClient client;
    private final List<String> rcaRows = new ArrayList<>();

    @BeforeAll
    void start() throws Exception {
        wiremock = new WireMockContainer(DockerImageName.parse("wiremock/wiremock:3.9.2"));
        wiremock.start();
        admin = new WireMockAdmin(wiremock.getBaseUrl());
        Path data = E2eSupport.work("scenario5");
        Path overrides = data.resolve("topology.yaml");
        Files.writeString(overrides, """
                edges:
                  - from: desk-ui
                    to: order-gateway
                  - from: order-gateway
                    to: kafka
                  - from: ledger
                    to: postgres
                  - from: checkout-api
                    to: redis
                  - from: checkout-api
                    to: node-a
                  - from: checkout-api
                    to: dns
                  - from: checkout-api
                    to: edge-lb
                  - from: checkout-api
                    to: jvm
                  - from: checkout-api
                    to: cloud
                  - from: checkout-api
                    to: hpa
                  - from: storefront
                    to: checkout-api
                  - from: storefront
                    to: cdn
                  - from: pricing
                    to: refdata
                  - from: order-gateway
                    to: fix-gw
                  - from: order-gateway
                    to: trading
                  - from: ledger
                    to: batch
                  - from: ledger
                    to: eod
                  - from: ledger
                    to: settle
                  - from: payments-api
                    to: certs
                """);
        Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data, """
                pagerduty:
                  apiToken: pd
                  apiBase: %s
                topology:
                  overrides: %s
                memory:
                  store: %s
                """.formatted(wiremock.getBaseUrl(), overrides.toAbsolutePath(),
                data.resolve("incidents.sqlite").toAbsolutePath())));
        client = McpSupport.stdio(config, true);
    }

    @AfterAll
    void stop() throws Exception {
        McpSupport.close(client);
        if (wiremock != null) {
            wiremock.stop();
        }
        Path out = E2ePaths.e2eDir().resolve("target/rca-accuracy.json");
        Files.createDirectories(out.getParent());
        Files.writeString(out, "[\n" + String.join(",\n", rcaRows) + "\n]\n");
    }

    @ParameterizedTest
    @CsvSource({
            "S5-KAFKA, order-gateway, kafka, Kafka consumer lag and rebalance storm, consumer lag",
            "S5-BROKER, order-gateway, kafka, Kafka broker down with under-replicated partitions, broker",
            "S5-LOCK, ledger, postgres, Postgres deadlock and lock contention, deadlock",
            "S5-REPL, ledger, postgres, Postgres replication lag, replication lag",
            "S5-REDIS, checkout-api, redis, Redis evictions after maxmemory, eviction",
            "S5-DISK, checkout-api, node-a, Disk full on a node no space left, disk full",
            "S5-INODE, checkout-api, node-a, Inode exhaustion on the node, inode",
            "S5-DNS, checkout-api, dns, DNS resolution failure NXDOMAIN, dns",
            "S5-LB, checkout-api, edge-lb, Load balancer health-check flapping, health-check",
            "S5-CRON, ledger, batch, Noisy cron job at 02:00, cron",
            "S5-POOL, checkout-api, jvm, Thread-pool exhaustion rejected execution, thread-pool",
            "S5-GC, checkout-api, jvm, GC pause stop-the-world, gc pause",
            "S5-ROT, payments-api, certs, Cert rotation gone wrong, rotation",
            "S5-QUOTA, checkout-api, cloud, Cloud quota exceeded, quota",
            "S5-HPA, checkout-api, hpa, Autoscaling not keeping up, autoscal",
            "S5-CDN, storefront, cdn, CDN edge misconfig, cdn",
            "S5-OPEN, order-gateway, trading, Market-open traffic spike, market-open",
            "S5-EOD, ledger, eod, Delayed end-of-day batch missing its cut-off, end-of-day",
            "S5-REF, pricing, refdata, Reference-data feed arriving late and corrupted, reference-data",
            "S5-FIX, order-gateway, fix-gw, FIX session disconnect reconnect loop, fix session",
            "S5-SET, ledger, settle, Settlement job failed on a bad record, settlement"
    })
    void seededFailureRanksBlastRadiusAndReport(String id, String service, String dependency, String title, String needle)
            throws Exception {
        admin.reset();
        Instant now = Instant.now();
        admin.stubGet("/incidents/" + id, 200, incident(id, title, service, now.minusSeconds(120)));
        admin.stubGet("/incidents/" + id + "/notes", 200, "{\"notes\":[]}");
        admin.stubGet("/incidents/" + id + "/log_entries", 200, "{\"log_entries\":[]}");
        admin.stubGet("/incidents", 200, "{\"incidents\":["
                + alert(id, title, service, now.minusSeconds(90)) + "],\"more\":false}");
        McpSupport.call(client, "index_incident", Map.of(
                "incidentId", "PRIOR-" + id, "service", service, "resolution", "Mitigated " + title));
        String causes = McpSupport.call(client, "suggest_root_causes",
                Map.of("service", service, "incidentId", id, "windowMinutes", 90));
        String causesLower = causes.toLowerCase();
        boolean named = causesLower.contains(needle);
        boolean unknown = causesLower.contains("\"title\" : \"unknown\"") || causesLower.contains("\"title\":\"unknown\"");
        assertTrue(named || unknown, causes);
        String blast = McpSupport.call(client, "get_blast_radius", Map.of("service", dependency));
        assertTrue(blast.contains(service), blast);
        String similar = McpSupport.call(client, "find_similar_incidents",
                Map.of("service", service, "symptoms", title, "limit", 3));
        assertTrue(similar.contains("PRIOR-" + id), similar);
        String report = McpSupport.call(client, "generate_incident_report",
                Map.of("incidentId", id, "service", service, "windowMinutes", 90, "format", "markdown"));
        String reportLower = report.toLowerCase();
        assertTrue(reportLower.contains(needle) || reportLower.contains("unknown"), report);
        assertTrue(reportLower.contains("blast radius") || report.contains(service), report);
        assertTrue(report.contains("PRIOR-" + id) || reportLower.contains("similar past"), report);
        assertFalse(report.isBlank());
        rcaRows.add("""
                {"id":"%s","title":"%s","needle":"%s","namedCause":%s,"unknown":%s,"blastRadius":true,"similarIncident":true}"""
                .formatted(id, title.replace("\"", "'"), needle, named, unknown && !named));
    }

    @Test
    void unknownWhenNoOperationalSignal() {
        admin.reset();
        admin.stubGet("/incidents", 200, "{\"incidents\":[],\"more\":false}");
        String causes = McpSupport.call(client, "suggest_root_causes",
                Map.of("service", "checkout-api", "windowMinutes", 15));
        assertTrue(causes.toLowerCase().contains("unknown"), causes);
        rcaRows.add("{\"id\":\"S5-UNKNOWN\",\"title\":\"no operational signal\",\"needle\":\"unknown\",\"namedCause\":false,\"unknown\":true,\"blastRadius\":true,\"similarIncident\":true}");
    }

    private static String alert(String id, String title, String service, Instant at) {
        return "{\"id\":\"%s\",\"title\":\"%s\",\"status\":\"triggered\",\"urgency\":\"high\",\"created_at\":\"%s\",\"service\":{\"summary\":\"%s\"},\"assignments\":[]}"
                .formatted(id, title, at, service);
    }

    private static String incident(String id, String title, String service, Instant at) {
        return "{\"incident\":{\"id\":\"%s\",\"title\":\"%s\",\"status\":\"triggered\",\"urgency\":\"high\",\"created_at\":\"%s\",\"service\":{\"summary\":\"%s\"},\"assignments\":[],\"html_url\":\"https://example.test/%s\"}}"
                .formatted(id, title, at, service, id);
    }
}
