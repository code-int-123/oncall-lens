package io.oncalllens;

import io.oncalllens.analysis.RootCauseAnalyzer;
import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.kb.HashEmbeddingProvider;
import io.oncalllens.kb.KnowledgeBase;
import io.oncalllens.memory.IncidentMemoryService;
import io.oncalllens.model.Models.CorrelationReport;
import io.oncalllens.report.IncidentReport;
import io.oncalllens.report.ReportRenderer;
import io.oncalllens.topology.TopologyModels.Edge;
import io.oncalllens.topology.TopologyService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Scenario5RegressionTest {
    @TempDir
    Path temp;

    @ParameterizedTest
    @CsvSource({
            "kafka, order-gateway, Kafka consumer lag and rebalance storm on the order bus, consumer lag",
            "kafka, order-gateway, Kafka broker down with under-replicated partitions, under-replicated",
            "postgres, ledger, Postgres deadlock and lock contention on settlements, deadlock",
            "postgres, ledger, Postgres replication lag behind the primary, replication lag",
            "redis, checkout-api, Redis evictions after maxmemory was hit, eviction",
            "node-a, checkout-api, Disk full on node-a: no space left, disk full",
            "node-a, checkout-api, Inode exhaustion on node-a, inode",
            "dns, checkout-api, DNS resolution failure NXDOMAIN for payments-api, dns",
            "edge-lb, checkout-api, Load balancer health-check flapping on the target group, health-check flap",
            "batch, ledger, Noisy cron job at 02:00 overlapping the batch window, cron",
            "jvm, checkout-api, Thread-pool exhaustion and rejected execution, thread-pool",
            "jvm, checkout-api, GC pause stop-the-world over 2s, gc pause",
            "certs, payments-api, Cert rotation gone wrong after secret rotation, rotation",
            "cloud, checkout-api, Cloud quota exceeded for the account, quota",
            "hpa, checkout-api, Autoscaling not keeping up with the queue, autoscal",
            "cdn, storefront, CDN edge misconfig serving a stale cache key, cdn",
            "trading, order-gateway, Market-open traffic spike at the opening auction, market-open",
            "eod, ledger, Delayed end-of-day batch missing its cut-off, end-of-day",
            "refdata, pricing, Reference-data feed arriving late and corrupted, reference-data",
            "fix, order-gateway, FIX session disconnect reconnect loop, fix session",
            "settle, ledger, Settlement job failed on a bad record, settlement"
    })
    void infraAndFinanceScenariosRankTheSeededCause(String dependency, String service, String title, String needle) {
        try (Fixture fixture = fixture()) {
            fixture.topology.record(new Edge(service, dependency, "trace", "tempo", Instant.parse("2026-12-01T00:00:00Z")));
            fixture.topology.record(new Edge("desk-ui", service, "trace", "tempo", Instant.parse("2026-12-01T00:00:00Z")));
            fixture.memory.index("INC-PRIOR-" + dependency, service, "Mitigated " + title, List.of("sre"));
            CorrelationReport correlation = correlation(service, title);
            var ranked = fixture.analyzer.suggest(correlation, title);
            String top = ranked.hypotheses().getFirst().title().toLowerCase();
            assertTrue(top.contains(needle) || ranked.hypotheses().getFirst().rationale().toLowerCase().contains(needle)
                            || top.contains(needle.replace("-", " ")),
                    ranked.hypotheses().getFirst().title());
            assertTrue(fixture.topology.blastRadius(dependency, Instant.parse("2026-12-01T01:00:00Z")).contains(service));
            List<Map<String, Object>> similar = fixture.memory.findSimilar(service, title, title, null, 3);
            assertFalse(similar.isEmpty());
            assertTrue(similar.stream().anyMatch(row -> String.valueOf(row.get("incidentId")).contains("INC-PRIOR-" + dependency)),
                    similar.toString());
            String report = fixture.renderer.render(report(service, title, ranked.hypotheses().getFirst().title(),
                    fixture.topology.blastRadius(dependency, null), similar), "markdown").body();
            assertTrue(report.toLowerCase().contains(needle) || report.contains(ranked.hypotheses().getFirst().title()), report);
            assertTrue(report.toLowerCase().contains("blast radius") || report.contains(service), report);
        }
    }

    @Test
    void similarSearchRanksThePriorWhoseResolutionNamesTheFailure() {
        try (Fixture fixture = fixture()) {
            fixture.memory.index("PRIOR-S5-REDIS", "checkout-api", "Mitigated Redis evictions after maxmemory", List.of("sre"));
            fixture.memory.index("PRIOR-S5-DISK", "checkout-api", "Mitigated Disk full on a node no space left", List.of("sre"));
            fixture.memory.index("PRIOR-S5-INODE", "checkout-api", "Mitigated Inode exhaustion on the node", List.of("sre"));
            fixture.memory.index("PRIOR-S5-DNS", "checkout-api", "Mitigated DNS resolution failure NXDOMAIN", List.of("sre"));
            fixture.memory.index("PRIOR-S5-LB", "checkout-api", "Mitigated Load balancer health-check flapping", List.of("sre"));
            fixture.memory.index("PRIOR-S5-POOL", "checkout-api", "Mitigated Thread-pool exhaustion rejected execution", List.of("sre"));
            fixture.memory.index("PRIOR-S5-GC", "checkout-api", "Mitigated GC pause stop-the-world", List.of("sre"));
            fixture.memory.index("PRIOR-S5-QUOTA", "checkout-api", "Mitigated Cloud quota exceeded", List.of("sre"));
            List<Map<String, Object>> dns = fixture.memory.findSimilar(
                    "checkout-api", "DNS resolution failure NXDOMAIN", null, null, 3);
            List<Map<String, Object>> quota = fixture.memory.findSimilar(
                    "checkout-api", "Cloud quota exceeded", null, null, 3);
            assertTrue(dns.stream().anyMatch(row -> "PRIOR-S5-DNS".equals(row.get("incidentId"))), dns.toString());
            assertTrue(quota.stream().anyMatch(row -> "PRIOR-S5-QUOTA".equals(row.get("incidentId"))), quota.toString());
        }
    }

    @Test
    void unknownWhenSignalsDoNotNameACause() {
        try (Fixture fixture = fixture()) {
            CorrelationReport correlation = new CorrelationReport(
                    "checkout-api", Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-01T01:00:00Z"),
                    List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                    List.of(), List.of(), List.of(), List.of(), "something odd happened");
            var ranked = fixture.analyzer.suggest(correlation, null);
            assertEquals("unknown", ranked.hypotheses().getFirst().title());
            String report = fixture.renderer.render(report("checkout-api", "something odd happened",
                    "unknown", List.of("checkout-api"), List.of()), "markdown").body();
            assertTrue(report.toLowerCase().contains("unknown"), report);
        }
    }

    @Test
    void coincidentalDeployDoesNotOutrankKafkaLag() {
        try (Fixture fixture = fixture()) {
            CorrelationReport correlation = new CorrelationReport(
                    "order-gateway", Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-01T01:00:00Z"),
                    List.of(alert("K1", "Kafka consumer lag and rebalance storm", "order-gateway")),
                    List.of(), List.of(), List.of(), List.of(),
                    List.of(new io.oncalllens.connector.api.model.ChangeEvent("CHG-DOCS", "github",
                            "order-gateway", "deploy", "docs typo deploy of order-gateway",
                            Instant.parse("2026-12-01T00:10:00Z"), "")),
                    List.of(), List.of(), List.of(), List.of(), "Kafka consumer lag");
            var ranked = fixture.analyzer.suggest(correlation, null);
            assertTrue(ranked.hypotheses().getFirst().title().toLowerCase().contains("kafka")
                    || ranked.hypotheses().getFirst().title().toLowerCase().contains("consumer"),
                    ranked.hypotheses().getFirst().title());
        }
    }

    private Fixture fixture() {
        AppConfig config = new AppConfig();
        config.dataDir = temp.resolve("s5-" + System.nanoTime());
        config.kb.paths = List.of();
        config.kb.store = temp.resolve("kb-" + System.nanoTime() + ".sqlite").toString();
        config.topology.store = temp.resolve("topo-" + System.nanoTime() + ".sqlite").toString();
        config.memory.store = temp.resolve("mem-" + System.nanoTime() + ".sqlite").toString();
        KnowledgeBase kb = new KnowledgeBase(config, null, new HashEmbeddingProvider(32));
        TopologyService topology = new TopologyService(config, null, null);
        IncidentMemoryService memory = new IncidentMemoryService(config, null, kb);
        RootCauseAnalyzer analyzer = new RootCauseAnalyzer(kb);
        analyzer.setTopology(topology);
        analyzer.setMemory(memory);
        return new Fixture(kb, topology, memory, analyzer, new ReportRenderer(config));
    }

    private static CorrelationReport correlation(String service, String title) {
        return new CorrelationReport(service, Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-01T01:00:00Z"),
                List.of(alert("A1", title, service)),
                List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), title);
    }

    private static Alert alert(String id, String title, String service) {
        return new Alert(id, "pagerduty", title, service, "high", "triggered",
                Instant.parse("2026-12-01T00:00:00Z"), "", Map.of());
    }

    private static IncidentReport report(String service, String title, String cause, List<String> blast,
                                         List<Map<String, Object>> similar) {
        List<IncidentReport.SimilarIncident> past = new ArrayList<>();
        for (Map<String, Object> row : similar) {
            past.add(new IncidentReport.SimilarIncident(
                    String.valueOf(row.getOrDefault("incidentId", "")),
                    String.valueOf(row.getOrDefault("title", "")),
                    String.valueOf(row.getOrDefault("service", "")),
                    String.valueOf(row.getOrDefault("whatFixedIt", "")),
                    String.valueOf(row.getOrDefault("score", ""))));
        }
        return new IncidentReport("INC-S5", service, title, title, "high",
                "Blast radius: " + String.join(", ", blast), "triggered",
                "2026-12-01T00:00:00Z", "2026-12-01T00:00:00Z", "unknown",
                "2026-12-01T00:00:00Z", "2026-12-01T01:00:00Z", List.of(),
                new IncidentReport.SuspectedCause(cause, "0.7", cause, List.of(), "hypothesis"),
                List.of(), past, List.of("none"), List.of("verify"), List.of("check"), List.of("pagerduty"),
                "hypothesis");
    }

    private record Fixture(KnowledgeBase kb, TopologyService topology, IncidentMemoryService memory,
                           RootCauseAnalyzer analyzer, ReportRenderer renderer) implements AutoCloseable {
        @Override
        public void close() {
            kb.close();
            topology.close();
            memory.close();
        }
    }
}
